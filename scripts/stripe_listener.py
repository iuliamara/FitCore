"""Private local configuration and Stripe CLI supervisor; standard library only."""
import argparse
import json
import os
from pathlib import Path
import re
import shutil
import signal
import subprocess
import sys
import time

ROOT = Path(__file__).resolve().parent.parent
API_VERSION = '2026-11-18.endive'
REQUIRED = ('FITCORE_STRIPE_ENABLED', 'FITCORE_STRIPE_SECRET_KEY',
            'FITCORE_STRIPE_ACCOUNT_ID', 'FITCORE_STRIPE_WEBHOOK_SECRET', 'FITCORE_SERVER_PORT')
EVENTS = ','.join(('checkout.session.completed', 'checkout.session.expired', 'invoice.paid',
                   'invoice.payment_failed', 'customer.subscription.created',
                   'customer.subscription.updated', 'customer.subscription.deleted'))


class ConfigurationError(Exception):
    pass


def read_environment(path, names=REQUIRED):
    """Never source/eval configuration. Match the PowerShell loader's grammar."""
    result = {}
    if not path.exists():
        return result
    allowed = set((ROOT / 'scripts/environment-variables.txt').read_text(encoding='utf-8').splitlines())
    try:
        if path.is_symlink() or not path.is_file() or path.stat().st_size > 1048576:
            raise OSError()
        text = path.read_text(encoding='utf-8-sig')
    except (OSError, UnicodeError):
        raise ConfigurationError('Cannot read environment file. Use a regular UTF-8 file (maximum 1 MiB) with private read permissions.') from None
    seen = set()
    for number, line in enumerate(text.split('\n'), 1):
        if re.search(r'[\x00-\x08\x0b-\x1f\x7f]', line):
            raise ConfigurationError(f'Invalid control character in environment file at line {number}.')
        entry = line.strip()
        if not entry or entry.startswith('#'):
            continue
        match = re.fullmatch(r'([A-Z][A-Z0-9_]*)\s*=(.*)', entry)
        if not match:
            raise ConfigurationError(f'Expected NAME=value in environment file at line {number}.')
        name, value = match[1], match[2].strip()
        if name not in allowed:
            raise ConfigurationError(f'Unsupported configuration name in environment file at line {number}. See scripts/environment-variables.txt.')
        if name in seen:
            raise ConfigurationError(f'Duplicate configuration name in environment file at line {number}.')
        seen.add(name)
        if value.startswith(('"', "'")):
            end = value.find(value[0], 1)
            if end < 0:
                raise ConfigurationError(f'Unclosed quoted value in environment file at line {number}.')
            tail = value[end + 1:].strip()
            if tail and not tail.startswith('#'):
                raise ConfigurationError(f'Unexpected text after quoted value in environment file at line {number}.')
            value = value[1:end]
        else:
            value = re.split(r'\s+#', value, maxsplit=1)[0].rstrip()
        if name in names:
            result[name] = value
    return result


def configuration(path, no_env_file=False, environ=None):
    environ = os.environ if environ is None else environ
    values = {} if no_env_file else read_environment(path)
    values.update({name: environ[name] for name in REQUIRED if name in environ})
    if values.get('FITCORE_STRIPE_ENABLED') != 'true':
        raise ConfigurationError('Set FITCORE_STRIPE_ENABLED=true for this sandbox listener.')
    key = values.get('FITCORE_STRIPE_SECRET_KEY', '')
    if not re.fullmatch(r'(sk|rk)_test_[A-Za-z0-9]+', key):
        raise ConfigurationError('Set a valid FITCORE_STRIPE_SECRET_KEY test credential privately.')
    if not re.fullmatch(r'acct_[A-Za-z0-9]+', values.get('FITCORE_STRIPE_ACCOUNT_ID', '')):
        raise ConfigurationError('Set FITCORE_STRIPE_ACCOUNT_ID for the intended sandbox.')
    secret = values.get('FITCORE_STRIPE_WEBHOOK_SECRET', '')
    if secret and not re.fullmatch(r'whsec_[A-Za-z0-9]+', secret):
        raise ConfigurationError('FITCORE_STRIPE_WEBHOOK_SECRET must be the current listener signing secret, or empty before first listener setup.')
    port = values.get('FITCORE_SERVER_PORT', '8081')
    if not re.fullmatch(r'[0-9]{1,5}', port) or not 1 <= int(port) <= 65535:
        raise ConfigurationError('FITCORE_SERVER_PORT must be an integer from 1 to 65535.')
    values['FITCORE_SERVER_PORT'] = str(int(port))
    return values


def stripe_environment(values, environ=None):
    environ = os.environ if environ is None else environ
    # Keep OS/WSL configuration but exclude unrelated app configuration and any
    # saved-shell Stripe overrides. The explicit test key supersedes saved login.
    child = {name: value for name, value in environ.items()
             if not name.startswith(('FITCORE_', 'STRIPE_', 'SPRING_', 'VITE_'))}
    child['STRIPE_API_KEY'] = values['FITCORE_STRIPE_SECRET_KEY']
    return child


def canonical(stripe, path, environment):
    try:
        result = subprocess.run([stripe, 'get', path, '--stripe-version', API_VERSION],
                                env=environment, stdin=subprocess.DEVNULL,
                                stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                                text=True, timeout=30, check=False)
        if result.returncode:
            raise ValueError()
        value = json.loads(result.stdout)
        if not isinstance(value, dict):
            raise ValueError()
        return value
    except (OSError, ValueError, subprocess.TimeoutExpired):
        raise ConfigurationError('Cannot verify the intended Stripe sandbox. Check the CLI, private test key, permissions and network; provider output is suppressed.') from None


def supervise(command, environment):
    child = None
    previous = {}
    requested_signal = 0
    stop_deadline = 0

    def stop(signum, _frame):
        nonlocal requested_signal, stop_deadline
        requested_signal, stop_deadline = signum, time.monotonic() + 10
        if child is not None and child.poll() is None:
            child.send_signal(signum)
        # Never re-enter Popen.wait from a signal handler: its waitpid lock may
        # already be held by the interrupted wait in this same thread.

    try:
        for sig in (signal.SIGINT, signal.SIGTERM):
            previous[sig] = signal.signal(sig, stop)
        child = subprocess.Popen(command, env=environment)
        if requested_signal:
            child.send_signal(requested_signal)
        while True:
            try:
                code = child.wait(timeout=.25)
                break
            except subprocess.TimeoutExpired:
                if requested_signal and time.monotonic() >= stop_deadline:
                    child.kill()
        if requested_signal:
            return 128 + requested_signal
        return code if code >= 0 else 128 - code
    finally:
        if child is not None and child.poll() is None:
            child.terminate()
            try:
                child.wait(timeout=10)
            except subprocess.TimeoutExpired:
                child.kill()
                child.wait()
        for sig, handler in previous.items():
            signal.signal(sig, handler)


class Options(argparse.ArgumentParser):
    def error(self, _message):
        self.exit(2, 'Invalid listener options. Use --help. Never put credentials in command arguments.\n')


def main(argv=None):
    parser = Options(description='FitCore sandbox listener. Readiness output/signing secret are private.')
    group = parser.add_mutually_exclusive_group()
    group.add_argument('--env-file', type=Path)
    group.add_argument('--no-env-file', action='store_true')
    args = parser.parse_args(argv)
    try:
        if args.env_file is not None and not args.env_file.exists():
            raise ConfigurationError('The explicitly selected environment file does not exist. Correct --env-file or use --no-env-file.')
        values = configuration(args.env_file or ROOT / '.env', args.no_env_file)
        stripe = shutil.which('stripe')
        if not stripe:
            raise ConfigurationError('Install the official Linux Stripe CLI in this WSL distribution.')
        environment = stripe_environment(values)
        account = canonical(stripe, '/v1/account', environment)
        if account.get('id') != values['FITCORE_STRIPE_ACCOUNT_ID']:
            raise ConfigurationError('Stripe account mismatch. Listener was not started; verify the intended sandbox key/account.')
        balance = canonical(stripe, '/v1/balance', environment)
        if balance.get('livemode') is not False:
            raise ConfigurationError('Stripe test mode could not be verified. Listener was not started.')
        print(f'Required snapshot API: {API_VERSION}. Before testing, check that --latest readiness reports this EXACT version; stop if it differs.', flush=True)
        print('Listener readiness/signing-secret output is PRIVATE. Copy the current whsec_ to private .env, then restart the backend. The saved CLI login is not modified.', flush=True)
        return supervise([stripe, 'listen', '--latest', '--events', EVENTS, '--forward-to',
                          f"http://127.0.0.1:{values['FITCORE_SERVER_PORT']}/api/billing/webhooks/stripe"], environment)
    except ConfigurationError as error:
        print(f'FitCore listener startup failed: {error}', file=sys.stderr)
        return 1
    except KeyboardInterrupt:
        return 130
    except OSError:
        print('FitCore listener could not start. Check local tool execution permissions.', file=sys.stderr)
        return 1


if __name__ == '__main__':
    sys.exit(main())
