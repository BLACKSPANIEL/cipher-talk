#!/usr/bin/env python3
"""Apply a SQL file one statement at a time over psql.

Supabase's pooler can drop a connection right after DDL that fires the
PostgREST ``sql_drop`` / ``ddl_command_end`` event triggers. A normal
``psql -f`` then fails on the *next* statement even though the DDL itself
succeeded. This runner opens a fresh psql process per statement, retries
when the connection was lost, and stops on a real SQL error.

Usage:
    python tools/apply_sql.py <database-url> <file.sql> [--dry-run]
"""

from __future__ import annotations

import os
import subprocess
import sys
import tempfile

PSQL = os.environ.get("PSQL", r"E:\toolchains\pgsql\bin\psql.exe")


def split_sql(text: str) -> list[str]:
    statements: list[str] = []
    buf: list[str] = []
    i = 0
    n = len(text)
    state = None
    dollar_tag = ""

    while i < n:
        ch = text[i]
        nxt = text[i + 1] if i + 1 < n else ""

        if state is None:
            if ch == "'":
                state = "single"
                buf.append(ch)
                i += 1
                continue
            if ch == '"':
                state = "double"
                buf.append(ch)
                i += 1
                continue
            if ch == "-" and nxt == "-":
                state = "line"
                buf.append(ch)
                i += 1
                continue
            if ch == "/" and nxt == "*":
                state = "block"
                buf.append(ch)
                i += 1
                continue
            if ch == "$":
                j = i + 1
                while j < n and (text[j].isalnum() or text[j] == "_"):
                    j += 1
                if j < n and text[j] == "$":
                    dollar_tag = text[i : j + 1]
                    state = "dollar"
                    buf.append(dollar_tag)
                    i = j + 1
                    continue
            if ch == ";":
                statement = "".join(buf).strip()
                if statement:
                    statements.append(statement)
                buf = []
                i += 1
                continue
            buf.append(ch)
            i += 1
            continue

        if state == "single":
            buf.append(ch)
            if ch == "'":
                if nxt == "'":
                    buf.append(nxt)
                    i += 2
                    continue
                state = None
            i += 1
            continue

        if state == "double":
            buf.append(ch)
            if ch == '"':
                if nxt == '"':
                    buf.append(nxt)
                    i += 2
                    continue
                state = None
            i += 1
            continue

        if state == "line":
            buf.append(ch)
            if ch == "\n":
                state = None
            i += 1
            continue

        if state == "block":
            buf.append(ch)
            if ch == "*" and nxt == "/":
                buf.append(nxt)
                state = None
                i += 2
                continue
            i += 1
            continue

        if state == "dollar":
            if text.startswith(dollar_tag, i):
                buf.append(dollar_tag)
                i += len(dollar_tag)
                state = None
                continue
            buf.append(ch)
            i += 1
            continue

    tail = "".join(buf).strip()
    if tail:
        statements.append(tail)
    return statements


def decode(data: bytes) -> str:
    for encoding in ("utf-8", "cp1251", "latin-1"):
        try:
            return data.decode(encoding)
        except UnicodeDecodeError:
            continue
    return data.decode("latin-1", "replace")


CONNECTION_LOST = (
    "server closed the connection",
    "connection to server was lost",
    "закрыл соединение",
    "соединение с сервером было потеряно",
    "could not connect",
)


def run_statement(url: str, statement: str) -> tuple[bool, str, bool]:
    env = dict(os.environ)
    env["PGCLIENTENCODING"] = "UTF8"
    handle, path = tempfile.mkstemp(suffix=".sql", text=True)
    try:
        with os.fdopen(handle, "w", encoding="utf-8", newline="\n") as file:
            file.write(statement)
            file.write("\n;\n")
        command = [PSQL, url, "-X", "-q", "-v", "ON_ERROR_STOP=1", "-f", path]
        result = subprocess.run(command, capture_output=True, env=env)
    finally:
        try:
            os.unlink(path)
        except OSError:
            pass
    output = decode(result.stdout)
    error = decode(result.stderr)
    lost = any(marker in (output + error).lower() for marker in CONNECTION_LOST)
    return result.returncode == 0, (output + error).strip(), lost


def main() -> int:
    if len(sys.argv) < 3:
        print(__doc__)
        return 2

    url = sys.argv[1]
    path = sys.argv[2]
    dry_run = "--dry-run" in sys.argv[3:]

    with open(path, "r", encoding="utf-8") as handle:
        statements = split_sql(handle.read())

    print(f"statements: {len(statements)}")
    if dry_run:
        for index, statement in enumerate(statements, 1):
            first = statement.splitlines()[0][:90]
            print(f"{index:03d}: {first}")
        return 0

    failures = 0
    for index, statement in enumerate(statements, 1):
        first = statement.splitlines()[0][:90]
        attempts = 0
        while True:
            attempts += 1
            ok, message, lost = run_statement(url, statement)
            if ok:
                print(f"{index:03d} OK   {first}")
                break
            if lost and attempts < 3:
                print(f"{index:03d} LOST {first} — retry {attempts}/3")
                continue
            failures += 1
            print(f"{index:03d} FAIL {first}")
            if message:
                print("     " + message.replace("\n", "\n     "))
            break

    print(f"done: {len(statements) - failures}/{len(statements)} ok, {failures} failed")
    return 1 if failures else 0


if __name__ == "__main__":
    raise SystemExit(main())
