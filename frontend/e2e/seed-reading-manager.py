"""Bootstrap only this run's newly registered reading-fixture manager."""
import json
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts"))
from dev_mysql import sql

manager, suffix = int(sys.argv[1]), sys.argv[2]
if not re.fullmatch(r"[0-9]{13}", suffix):
    raise ValueError("Expected a reading-fixture timestamp")
state = json.loads((ROOT / "runtime/dev-mysql.json").read_text(encoding="utf-8-sig"))
if (ROOT / "runtime").resolve() not in Path(state["scratch"]).resolve().parents:
    raise ValueError("Database must belong to this workspace runtime")
binary = Path(r"D:\develop\mysql8.0\bin")
count = sql(binary, state, f"USE tcm_stage_one; SELECT COUNT(*) FROM sys_users WHERE id={manager} AND username='read_technician_{suffix}' AND created_at>UTC_TIMESTAMP()-INTERVAL 10 MINUTE")
if count != "1":
    raise ValueError("Refusing an existing or unrelated account")
sql(binary, state, f"USE tcm_stage_one; INSERT INTO sys_user_roles(user_id,role_id,granted_by) SELECT {manager},id,{manager} FROM sys_roles WHERE code='ADMIN';")
print("Granted the new synthetic reading manager only.")
