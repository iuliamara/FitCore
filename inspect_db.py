"""Inspect only schema/counts using an explicit, read-only SQLite snapshot."""

import argparse
import contextlib
import json
from pathlib import Path
import sqlite3


def inspect_database(path):
    if not path.is_absolute():
        raise ValueError("Supply an absolute database path; there is no default database.")
    path = path.resolve(strict=True)
    if not path.is_file():
        raise ValueError("The database must be an existing regular file.")
    if any(Path(str(path) + suffix).exists() for suffix in ("-wal", "-shm", "-journal")):
        raise ValueError("Stop the database owner or inspect a consistent separate snapshot; sidecar files exist.")
    # immutable prevents even sidecar creation. Never open a historical file writable.
    with contextlib.closing(sqlite3.connect(path.as_uri() + "?mode=ro&immutable=1", uri=True)) as connection:
        connection.execute("PRAGMA query_only=ON")
        connection.execute("PRAGMA foreign_keys=ON")
        names = [row[0] for row in connection.execute(
            "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' ORDER BY name"
        )]
        tables = {}
        for name in names:
            quoted = '"' + name.replace('"', '""') + '"'
            tables[name] = {
                "rows": connection.execute("SELECT count(*) FROM " + quoted).fetchone()[0],
                "columns": [
                    {"name": row[1], "type": row[2], "required": bool(row[3]), "primary_key": bool(row[5])}
                    for row in connection.execute("PRAGMA table_info(" + quoted + ")")
                ],
                "foreign_key_count": len(connection.execute("PRAGMA foreign_key_list(" + quoted + ")").fetchall()),
                "indexes": [
                    {"name": row[1], "unique": bool(row[2])}
                    for row in connection.execute("PRAGMA index_list(" + quoted + ")")
                ],
            }
        return {
            "path": str(path),
            "read_only": True,
            "quick_check_ok": connection.execute("PRAGMA quick_check").fetchone()[0] == "ok",
            "foreign_key_violations": len(connection.execute("PRAGMA foreign_key_check").fetchall()),
            "tables": tables,
        }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("database", type=Path, help="absolute path of an existing, closed SQLite database")
    arguments = parser.parse_args()
    try:
        report = inspect_database(arguments.database)
    except (ValueError, OSError, sqlite3.Error) as failure:
        parser.error(str(failure))
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
