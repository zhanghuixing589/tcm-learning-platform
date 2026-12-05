"""Grant only an isolated, newly registered P1 acceptance manager."""
import json
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts"))
from dev_mysql import sql

manager, target = (int(value) for value in sys.argv[1:3])
prefix = sys.argv[3]
if manager == target or not re.fullmatch(r"rp_[0-9]{13}", prefix):
    raise ValueError("Expected distinct new acceptance accounts")
state = json.loads((ROOT / "runtime/dev-mysql.json").read_text(encoding="utf-8-sig"))
if (ROOT / "runtime").resolve() not in Path(state["scratch"]).resolve().parents:
    raise ValueError("Database must belong to this workspace runtime")
binary = Path(r"D:\develop\mysql8.0\bin")
count = sql(binary, state, f"USE tcm_stage_one; SELECT COUNT(*) FROM sys_users WHERE (id={manager} AND username='{prefix}_manager') OR (id={target} AND username='{prefix}_target')")
if count != "2":
    raise ValueError("Refusing to modify an existing or unrelated account")
sql(binary, state, f"USE tcm_stage_one; INSERT INTO sys_user_roles(user_id,role_id,granted_by) SELECT {manager},id,{manager} FROM sys_roles WHERE code='ADMIN';")
print("Granted the synthetic P1 manager only.")
