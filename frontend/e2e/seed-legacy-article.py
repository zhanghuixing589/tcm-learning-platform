"""Synthetic CONTENT_OPERATOR bootstrap for read-only legacy ARTICLE acceptance."""
import json
from pathlib import Path
import re
import sys
ROOT=Path(__file__).resolve().parents[2]
sys.path.insert(0,str(ROOT/'scripts'))
from dev_mysql import sql
reviewer,author=int(sys.argv[1]),int(sys.argv[2]);prefix=sys.argv[3]
if reviewer==author or not re.fullmatch(r'rp_[0-9]{13}',prefix):raise ValueError('Expected distinct new synthetic accounts')
state=json.loads((ROOT/'runtime/dev-mysql.json').read_text(encoding='utf-8-sig'))
if (ROOT/'runtime').resolve() not in Path(state['scratch']).resolve().parents:raise ValueError('Not this checkout isolated database')
protected=json.loads((ROOT/'runtime/role-permission-p0/snapshot.json').read_text(encoding='utf-8-sig'))
if any(int(u['userId']) in {reviewer,author} for u in protected['accounts']):raise ValueError('Refusing a protected baseline account')
binary=Path('D:/develop/mysql8.0/bin')
count=sql(binary,state,f"USE tcm_stage_one; SELECT COUNT(*) FROM sys_users WHERE created_at>UTC_TIMESTAMP()-INTERVAL 10 MINUTE AND ((id={reviewer} AND username='{prefix}_reviewer') OR (id={author} AND username='{prefix}_target'))")
if count!='2':raise ValueError('Refusing existing or unrelated accounts')
sql(binary,state,f"USE tcm_stage_one; INSERT IGNORE INTO sys_user_roles(user_id,role_id) SELECT {reviewer},id FROM sys_roles WHERE code='CONTENT_OPERATOR'")
task=None
if len(sys.argv)>4:
    revision=int(sys.argv[4])
    task=sql(binary,state,f"USE tcm_stage_one; SELECT CAST(t.id AS CHAR) FROM review_tasks t JOIN content_revisions v ON v.id=t.revision_id JOIN content_resources r ON r.id=v.resource_id WHERE v.id={revision} AND t.submitted_by={author} AND r.owner_id={author} AND r.resource_type='ARTICLE'")
    if not task.isdigit():raise ValueError('Expected this synthetic author revision only')
print(json.dumps({'syntheticOperatorHistoryOnly':True,'taskId':task}))
