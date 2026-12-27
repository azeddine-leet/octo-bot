#!/usr/bin/env python3
"""Runs supabase/tests/anonymity_audit.sql against the production project and
fails (exit 1) if any assertion comes back true — i.e. if the authenticated
role could ever see asker identity.

Usage:
  SUPABASE_PAT=sbp_... SUPABASE_PROJECT_REF=xxx python3 scripts/anonymity_check.py
"""

import json
import os
import subprocess
import sys
import urllib.request

REF = os.environ.get("SUPABASE_PROJECT_REF", "svizwxcvertrkhsdpfld")

def get_pat() -> str:
    pat = os.environ.get("SUPABASE_PAT", "").strip()
    if pat:
        return pat
    # Local fallback: the Supabase CLI token in the macOS keychain.
    for service in ("supabase-cli", "supabase", "Supabase CLI"):
        out = subprocess.run(
            ["security", "find-generic-password", "-s", service, "-w"],
            capture_output=True, text=True,
        ).stdout.strip()
        if out:
            return out
    return ""

def main() -> int:
    pat = get_pat()
    if not pat:
        print("FAIL: no SUPABASE_PAT found (env or keychain)")
        return 1

    sql_path = os.path.join(os.path.dirname(__file__), "..", "supabase", "tests", "anonymity_audit.sql")
    with open(sql_path) as f:
        sql = f.read()

    req = urllib.request.Request(
        f"https://api.supabase.com/v1/projects/{REF}/database/query",
        method="POST",
        data=json.dumps({"query": sql}).encode(),
        headers={"Authorization": f"Bearer {pat}", "Content-Type": "application/json"},
    )
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            rows = json.load(resp)
    except urllib.error.HTTPError as e:
        print(f"FAIL: audit query errored HTTP {e.code}: {e.read().decode()[:200]}")
        return 1

    result = rows[0].get("result") if rows else None
    if not isinstance(result, dict):
        print(f"FAIL: unexpected response {rows!r}")
        return 1

    failures = 0
    for key, value in result.items():
        bad = bool(value)  # every assertion must be false
        print(f"{'FAIL' if bad else 'pass'}  {key} = {value}")
        failures += 1 if bad else 0

    if failures:
        print(f"\n{ failures } anonymity assertion(s) violated — fix before shipping.")
        return 1
    print("\nAnonymity contract intact: authenticated role cannot read asker identity.")
    return 0

if __name__ == "__main__":
    sys.exit(main())
