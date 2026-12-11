"""G4 browser fixtures are allowed only in an explicitly owned, disposable UUID schema."""
import json
import os
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'scripts'))
from dev_mysql import sql

schema = os.environ.get('E2E_G4_SCHEMA', '')
if not re.fullmatch(r'g4_browser_[a-f0-9]{32}', schema):
    raise ValueError('G4 browser acceptance requires its disposable UUID schema')
state_file = Path(os.environ['E2E_G4_DB_STATE']).resolve()
if not state_file.is_relative_to((ROOT / 'runtime/governance-g4').resolve()):
    raise ValueError('Browser fixtures require the dedicated G4 test engine state')
state = json.loads(state_file.read_text(encoding='utf-8-sig'))
if not Path(state['scratch']).resolve().is_relative_to((ROOT / 'runtime').resolve()):
    raise ValueError('MySQL must belong to this workspace')
binary = Path(r'D:\develop\mysql8.0\bin')
action = sys.argv[1]
if action == 'roles':
    owner, other, governor, admin = [int(v) for v in sys.argv[2:6]]
    ids = ','.join(str(v) for v in (owner, other, governor, admin))
    if sql(binary, state, f"USE `{schema}`; SELECT COUNT(*) FROM sys_users WHERE id IN ({ids}) AND username LIKE 'g4ui_%'") != '4':
        raise ValueError('Expected four synthetic G4 accounts')
    sql(binary, state, f"USE `{schema}`; UPDATE sys_users SET created_at=UTC_TIMESTAMP(3)-INTERVAL 8 DAY WHERE id IN ({ids}); INSERT INTO sys_user_roles(user_id,role_id) SELECT {admin},id FROM sys_roles WHERE code='ADMIN'; INSERT INTO sys_user_roles(user_id,role_id) SELECT {governor},id FROM sys_roles WHERE code='COMMUNITY_MODERATOR';")
elif action == 'due':
    circle = int(sys.argv[2])
    sql(binary, state, f"USE `{schema}`; UPDATE community_circles SET deadline=UTC_TIMESTAMP(3)-INTERVAL 1 SECOND WHERE id={circle} AND lifecycle='OBSERVING';")
else:
    raise ValueError('Unsupported fixture action')
print('Updated only the owned G4 browser schema.')
