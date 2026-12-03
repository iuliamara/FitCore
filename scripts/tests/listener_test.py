"""Offline WSL tests. Fake executable only: no Stripe credentials or requests."""
import importlib.util
import json
import os
from pathlib import Path
import signal
import subprocess
import sys
import tempfile
import time
import unittest

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location('stripe_listener', ROOT / 'scripts/stripe_listener.py')
listener = importlib.util.module_from_spec(spec)
spec.loader.exec_module(listener)


class ListenerTests(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory(prefix='fitcore listener tests ')
        self.addCleanup(self.temporary.cleanup)
        self.directory = Path(self.temporary.name)
        self.env_file = self.directory / '.env'
        self.env_file.write_text('FITCORE_STRIPE_ENABLED=true\nFITCORE_STRIPE_SECRET_KEY=sk_test_fixture\nFITCORE_STRIPE_ACCOUNT_ID=acct_fixture\nFITCORE_SERVER_PORT=18092\n')
        self.capture = self.directory / 'calls.jsonl'
        self.environment = {name: value for name, value in os.environ.items()
                            if not name.startswith(('FITCORE_', 'STRIPE_'))}
        self.environment.update(PATH=str(self.directory) + os.pathsep + os.environ['PATH'],
                                FAKE_CAPTURE=str(self.capture), FAKE_MODE='valid',
                                STRIPE_API_KEY='sk_test_wrongSavedShellKey',
                                FITCORE_DEMO_PASSWORD='SYNTHETIC_PRIVATE_VALUE')
        fake = self.directory / 'stripe'
        fake.write_text('''#!/usr/bin/python3
import json,os,signal,sys,time
args=sys.argv[1:]
with open(os.environ['FAKE_CAPTURE'],'a') as out:
    out.write(json.dumps({'args':args,'pid':os.getpid(),'correctKey':os.environ.get('STRIPE_API_KEY')=='sk_test_fixture','unnecessaryBackendEnv':any(k.startswith('FITCORE_') for k in os.environ)})+'\\n')
mode=os.environ['FAKE_MODE']
if args[0]=='get':
    if mode=='badResponse': print('SYNTHETIC_PRIVATE_VALUE',file=sys.stderr);sys.exit(1)
    if mode=='malformed': print('SYNTHETIC_PRIVATE_VALUE');sys.exit(0)
    if args[1]=='/v1/account': print(json.dumps({'id':'acct_other' if mode=='mismatch' else 'acct_fixture'}))
    else: print(json.dumps({'livemode':True if mode=='live' else 'false' if mode=='stringFalse' else False}))
elif args[0]=='listen':
    print('Ready! Stripe API Version [2026-11-18.endive]. whsec_fixture',flush=True)
    if mode=='hang':
        signal.signal(signal.SIGTERM,lambda *_:sys.exit(0))
        while True:time.sleep(.05)
    sys.exit(7 if mode=='exit7' else 0)
else:sys.exit(91)
''')
        fake.chmod(0o700)

    def run_listener(self, *, mode='valid', extra=(), environment=None):
        env = self.environment.copy() if environment is None else environment.copy()
        env['FAKE_MODE'] = mode
        return subprocess.run(['bash', str(ROOT / 'scripts/start-stripe.sh'), '--env-file', str(self.env_file), *extra],
                              cwd=self.directory, env=env, text=True, capture_output=True, timeout=15)

    def calls(self):
        return [json.loads(line) for line in self.capture.read_text().splitlines()] if self.capture.exists() else []

    def reject(self, result):
        self.assertNotEqual(result.returncode, 0)
        self.assertNotIn('SYNTHETIC_PRIVATE_VALUE', result.stdout + result.stderr)
        self.assertNotIn('sk_test_fixture', result.stdout + result.stderr)
        self.assertFalse(any(call['args'][0] == 'listen' for call in self.calls()))

    def test_literal_windows_paths_spaces_comments_and_equals(self):
        self.env_file.write_text('JAVA_HOME="C:\\Program Files\\Java\\jdk-21" # comment\nFITCORE_DEMO_PASSWORD=one=two#literal # comment\n')
        values = listener.read_environment(self.env_file, names=('JAVA_HOME', 'FITCORE_DEMO_PASSWORD'))
        self.assertEqual(values['JAVA_HOME'], r'C:\Program Files\Java\jdk-21')
        self.assertEqual(values['FITCORE_DEMO_PASSWORD'], 'one=two#literal')

    def test_bom_and_crlf(self):
        self.env_file.write_bytes(b'\xef\xbb\xbfFITCORE_SERVER_PORT=18092\r\n')
        self.assertEqual(listener.read_environment(self.env_file), {'FITCORE_SERVER_PORT': '18092'})

    def test_quotes_preserve_hash_and_spaces(self):
        self.env_file.write_text("FITCORE_STRIPE_SECRET_KEY=' x=y # literal ' # comment\n")
        self.assertEqual(listener.read_environment(self.env_file)['FITCORE_STRIPE_SECRET_KEY'], ' x=y # literal ')

    def test_shell_syntax_is_data_not_execution(self):
        marker = self.directory / 'must-not-exist'
        self.env_file.write_text('FITCORE_STRIPE_SECRET_KEY=$(touch "' + str(marker) + '")\n')
        values = listener.read_environment(self.env_file)
        self.assertTrue(values['FITCORE_STRIPE_SECRET_KEY'].startswith('$('))
        self.assertFalse(marker.exists())
        self.reject(self.run_listener())

    def test_unrequired_backend_values_are_not_returned(self):
        with self.env_file.open('a') as file:
            file.write('FITCORE_DEMO_PASSWORD=SYNTHETIC_PRIVATE_VALUE\nJAVA_HOME=C:\\Java\n')
        self.assertNotIn('FITCORE_DEMO_PASSWORD', listener.read_environment(self.env_file))

    def test_duplicate_names_fail(self):
        with self.env_file.open('a') as file:
            file.write('FITCORE_SERVER_PORT=8081\n')
        self.reject(self.run_listener())

    def test_unknown_vite_name_fails(self):
        self.env_file.write_text('VITE_KEY=SYNTHETIC_PRIVATE_VALUE\n')
        self.reject(self.run_listener())

    def test_export_is_not_accepted(self):
        self.env_file.write_text('export FITCORE_STRIPE_SECRET_KEY=SYNTHETIC_PRIVATE_VALUE\n')
        self.reject(self.run_listener())

    def test_unclosed_quote_is_sanitized(self):
        self.env_file.write_text('FITCORE_STRIPE_SECRET_KEY="SYNTHETIC_PRIVATE_VALUE\n')
        self.reject(self.run_listener())

    def test_trailing_quote_text_is_rejected(self):
        self.env_file.write_text('FITCORE_STRIPE_SECRET_KEY="x"SYNTHETIC_PRIVATE_VALUE\n')
        self.reject(self.run_listener())

    def test_control_characters_fail(self):
        self.env_file.write_bytes(b'FITCORE_STRIPE_SECRET_KEY=a\x00b\n')
        self.reject(self.run_listener())

    def test_process_values_take_precedence_including_empty(self):
        values = listener.configuration(self.env_file, environ={'FITCORE_SERVER_PORT': '18093'})
        self.assertEqual(values['FITCORE_SERVER_PORT'], '18093')
        with self.assertRaises(listener.ConfigurationError):
            listener.configuration(self.env_file, environ={'FITCORE_STRIPE_SECRET_KEY': ''})

    def test_no_file_mode_supports_environment_only(self):
        self.env_file.write_text('MALFORMED')
        values = listener.configuration(self.env_file, no_env_file=True, environ={
            'FITCORE_STRIPE_ENABLED': 'true', 'FITCORE_STRIPE_SECRET_KEY': 'sk_test_fixture', 'FITCORE_STRIPE_ACCOUNT_ID': 'acct_fixture'})
        self.assertEqual(values['FITCORE_SERVER_PORT'], '8081')

    def test_missing_and_live_keys_stop_before_any_cli_call(self):
        for key in ('', 'sk_live_fixture'):
            self.env_file.write_text('FITCORE_STRIPE_ENABLED=true\nFITCORE_STRIPE_SECRET_KEY=' + key + '\nFITCORE_STRIPE_ACCOUNT_ID=acct_fixture')
            self.reject(self.run_listener())
        self.assertEqual(self.calls(), [])

    def test_disabled_listener_stops_before_cli(self):
        env = self.environment | {'FITCORE_STRIPE_ENABLED': 'false'}
        self.reject(self.run_listener(environment=env))
        self.assertEqual(self.calls(), [])

    def test_invalid_port_stops_before_cli(self):
        self.reject(self.run_listener(environment=self.environment | {'FITCORE_SERVER_PORT': '65536'}))
        self.assertEqual(self.calls(), [])

    def test_signing_secret_is_optional_before_first_start_but_validated_if_present(self):
        with self.assertRaises(listener.ConfigurationError):
            listener.configuration(self.env_file, environ={'FITCORE_STRIPE_WEBHOOK_SECRET': 'SYNTHETIC_PRIVATE_VALUE'})
        self.assertEqual(listener.configuration(self.env_file, environ={})['FITCORE_STRIPE_SECRET_KEY'], 'sk_test_fixture')

    def test_canonical_account_mismatch_stops_before_balance_and_listener(self):
        self.reject(self.run_listener(mode='mismatch'))
        self.assertEqual(len(self.calls()), 1)

    def test_canonical_live_balance_is_rejected(self):
        self.reject(self.run_listener(mode='live'))

    def test_false_string_is_not_test_mode_proof(self):
        self.reject(self.run_listener(mode='stringFalse'))

    def test_provider_errors_are_redacted(self):
        self.reject(self.run_listener(mode='badResponse'))

    def test_malformed_provider_json_is_redacted(self):
        self.reject(self.run_listener(mode='malformed'))

    def test_listener_uses_correct_account_key_port_latest_events_and_no_profile_writes(self):
        before = self.env_file.read_bytes()
        result = self.run_listener()
        self.assertEqual(result.returncode, 0, 'Valid mocked listener failed')
        calls = self.calls()
        self.assertEqual(len(calls), 3)
        self.assertTrue(all(call['correctKey'] and not call['unnecessaryBackendEnv'] for call in calls))
        self.assertTrue(all('sk_test_fixture' not in ' '.join(call['args']) for call in calls))
        self.assertEqual(calls[0]['args'], ['get', '/v1/account', '--stripe-version', listener.API_VERSION])
        self.assertEqual(calls[1]['args'], ['get', '/v1/balance', '--stripe-version', listener.API_VERSION])
        self.assertEqual(calls[2]['args'], ['listen', '--latest', '--events', listener.EVENTS, '--forward-to', 'http://127.0.0.1:18092/api/billing/webhooks/stripe'])
        self.assertIn('EXACT version', result.stdout)
        self.assertNotIn('sk_test_fixture', result.stdout + result.stderr)
        self.assertEqual(self.env_file.read_bytes(), before)

    def test_listener_exit_code_is_preserved(self):
        self.assertEqual(self.run_listener(mode='exit7').returncode, 7)

    def test_explicit_missing_file_does_not_fall_back_to_process_configuration(self):
        self.env_file.unlink()
        self.reject(self.run_listener(environment=self.environment | {
            'FITCORE_STRIPE_ENABLED': 'true', 'FITCORE_STRIPE_SECRET_KEY': 'sk_test_fixture', 'FITCORE_STRIPE_ACCOUNT_ID': 'acct_fixture'}))
        self.assertEqual(self.calls(), [])

    def test_sigterm_stops_only_owned_listener_and_returns_143(self):
        env = self.environment | {'FAKE_MODE': 'hang'}
        process = subprocess.Popen(['bash', str(ROOT / 'scripts/start-stripe.sh'), '--env-file', str(self.env_file)],
                                   cwd=self.directory, env=env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        try:
            deadline = time.monotonic() + 10
            while len(self.calls()) < 3 and time.monotonic() < deadline:
                time.sleep(.05)
            calls = self.calls()
            self.assertEqual(len(calls), 3)
            process.send_signal(signal.SIGTERM)
            self.assertEqual(process.wait(timeout=12), 143)
            with self.assertRaises(ProcessLookupError):
                os.kill(calls[-1]['pid'], 0)
        finally:
            if process.poll() is None:
                process.kill()
                process.wait()


if __name__ == '__main__':
    unittest.main()
