"""Seed only newly registered, prefixed acceptance accounts in the isolated database."""
import json
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts"))
from dev_mysql import sql

manager, target = (int(value) for value in sys.argv[1:3])
prefix = sys.argv[3]
if manager == target or not re.fullmatch(r"uf_[0-9]{13}", prefix):
    raise ValueError("Expected distinct newly registered acceptance accounts")
state = json.loads((ROOT / "runtime/dev-mysql.json").read_text(encoding="utf-8-sig"))
scratch = Path(state["scratch"]).resolve()
if (ROOT / "runtime").resolve() not in scratch.parents:
    raise ValueError("Acceptance database must be isolated under this workspace")
binary = Path(r"D:\develop\mysql8.0\bin")
count = sql(binary, state, f"USE tcm_stage_one; SELECT COUNT(*) FROM sys_users WHERE (id={manager} AND username='{prefix}_manager') OR (id={target} AND username='{prefix}_target')")
if count != "2":
    raise ValueError("Refusing to modify an existing or unrelated account")

def text(value):
    return "CONVERT(0x" + value.encode("utf-8").hex() + " USING utf8mb4)"

statements = ["USE tcm_stage_one", "START TRANSACTION",
              f"INSERT INTO sys_user_roles(user_id,role_id,granted_by) SELECT {manager},id,{manager} FROM sys_roles WHERE code='ADMIN'"]
for index in range(1, 24):
    status = "DISABLED" if index % 3 == 0 else "ACTIVE"
    role = "ADMIN" if index == 1 else "CONTRIBUTOR" if index % 2 == 0 else "REVIEWER"
    nickname = prefix + "特殊昵称%_" if index == 23 else f"筛选验收用户 {index}"
    statements += [
        f"INSERT INTO sys_users(username,password_hash,nickname,status) SELECT '{prefix}_user_{index}',password_hash,{text(nickname)},'{status}' FROM sys_users WHERE id={target}",
        "SET @user=LAST_INSERT_ID()",
        f"INSERT INTO sys_user_roles(user_id,role_id,granted_by) SELECT @user,id,{manager} FROM sys_roles WHERE code IN ('LEARNER','{role}')",
    ]
statements += ["COMMIT"]
sql(binary, state, ";\n".join(statements) + ";")
print("Created isolated synthetic account search fixtures.")
