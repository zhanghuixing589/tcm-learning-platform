"""Grant inert REVIEWER only to a newly registered synthetic P6 acceptance user."""
import json
from pathlib import Path
import re
import sys
ROOT=Path(__file__).resolve().parents[2]
sys.path.insert(0,str(ROOT/'scripts'))
from dev_mysql import sql
subject=int(sys.argv[1]);prefix=sys.argv[2]
if not re.fullmatch(r'rp_[0-9]{13}',prefix):raise ValueError('Expected new synthetic prefix')
state=json.loads((ROOT/'runtime/dev-mysql.json').read_text(encoding='utf-8-sig'))
if (ROOT/'runtime').resolve() not in Path(state['scratch']).resolve().parents:raise ValueError('Not checkout-owned database')
binary=Path('D:/develop/mysql8.0/bin')
count=sql(binary,state,f"USE tcm_stage_one; SELECT COUNT(*) FROM sys_users WHERE id={subject} AND username='{prefix}_target' AND created_at>UTC_TIMESTAMP()-INTERVAL 10 MINUTE;")
if count!='1':raise ValueError('Refusing unrelated or existing account')
sql(binary,state,f"USE tcm_stage_one; INSERT INTO sys_user_roles(user_id,role_id) SELECT {subject},id FROM sys_roles WHERE code='REVIEWER';")
print('Granted inert historical identity to this synthetic user only.')
