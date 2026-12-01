"""Retire only this suite's newly-created synthetic discussion; preserve all rows."""
from pathlib import Path
import importlib.util, json, sys
root = Path(__file__).resolve().parents[2]
resource, owner = sys.argv[1:3]
assert resource.isdigit() and owner.isdigit() and int(resource)>0 and int(owner)>0
spec=importlib.util.spec_from_file_location('topic_test_mysql', root/'scripts/dev_mysql.py')
m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
state=json.loads((root/'runtime/dev-mysql.json').read_text(encoding='utf-8-sig'))
assert (root/'runtime').resolve() in Path(state['scratch']).resolve().parents
sql=f"""USE tcm_stage_one;
UPDATE content_resources r JOIN content_revisions v ON v.id=r.published_revision_id AND v.resource_id=r.id
SET r.visibility_status='SUSPENDED'
WHERE r.id={resource} AND r.owner_id={owner} AND r.resource_type='POST'
AND LEFT(v.title,7)='TAG_UI_' AND r.created_at>=UTC_TIMESTAMP()-INTERVAL 2 HOUR;
"""
result=m.sql(Path('D:/develop/mysql8.0/bin'),state,sql+f"SELECT visibility_status FROM content_resources WHERE id={resource} AND owner_id={owner};")
assert result.strip()=='SUSPENDED', 'Synthetic topic post was not retired; inspect its guarded identity.'
