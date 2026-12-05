"""Refresh only the untouched generated draft in P6-migration-verification.md. Read-only DB."""
import hashlib
import json
from pathlib import Path
import re
from datetime import datetime,timezone

ROOT=Path(__file__).resolve().parents[1]
TARGET=ROOT/'docs/superpowers/plans/P6-migration-verification.md'


def cell(value):return str(value if value is not None else '-').replace('|','\\|').replace('\n',' ')


def account_proposal(row):
    roles=set((row.get('roles') or '').split(','))
    candidate=[]
    if 'ADMIN' in roles:candidate.append('原ADMIN保留候选；仅技术/知识类型配置，不加专业')
    if 'CONTENT_OPERATOR' in roles or row.get('article',0):candidate.append('内容运营候选；核实一般ARTICLE/学习/科普职责')
    if 'PROFESSIONAL_REVIEWER' in roles or row.get('source',0) or row.get('knowledge',0) or row.get('science',0):candidate.append('专业职责候选；资质、操作、领域和期限须逐项核验')
    if 'COMMUNITY_MODERATOR' in roles:candidate.append('原社区治理角色保留候选；核实职责，不混同内容审核')
    if not candidate:candidate.append('保留原基础角色候选；旧REVIEWER职责另核，不自动提升')
    return {'status':'REQUIRES_DUTY_VERIFICATION','candidate':'；'.join(candidate),'approvedRoles':None,'professionalScope':None}


def source_proposal(row):
    return {'status':'REQUIRES_PURPOSE_VERIFICATION','candidate':'保留SOURCE候选；SCIENCE/DUAL须人工确认、独立审核发布',
            'approvedUses':None,'grantPublication':False,'grantRag':False}


def render_account(row):
    proposal=account_proposal(row)
    counts='/'.join(str(row.get(name,0)) for name in ['source','knowledge','article','science'])
    return '| '+' | '.join(map(cell,['U-'+str(row['id']),row['status'],row.get('roles') or '-',str(row.get('validGrants',0))+'/'+str(row.get('grants',0)),counts,proposal['candidate'],'待核职责/任命依据；专业资格/范围另核；未授权']))+' |'


def collect():
    from dev_mysql import sql
    state=json.loads((ROOT/'runtime/dev-mysql.json').read_text(encoding='utf-8-sig'))
    if (ROOT/'runtime').resolve() not in Path(state['scratch']).resolve().parents:raise ValueError('Only checkout-owned isolated MySQL is supported')
    queries=["USE tcm_stage_one","SET time_zone='+00:00'","START TRANSACTION WITH CONSISTENT SNAPSHOT, READ ONLY"]
    queries.append("""SELECT JSON_OBJECT('kind','role','id',r.id,'code',r.code,'permissions',GROUP_CONCAT(p.code ORDER BY p.code SEPARATOR ',')) FROM sys_roles r LEFT JOIN sys_role_permissions rp ON rp.role_id=r.id LEFT JOIN sys_permissions p ON p.id=rp.permission_id GROUP BY r.id,r.code ORDER BY r.id""")
    queries.append("""SELECT JSON_OBJECT('kind','account','id',u.id,'status',u.status,
      'roles',(SELECT GROUP_CONCAT(r.code ORDER BY r.code SEPARATOR ',') FROM sys_user_roles ur JOIN sys_roles r ON r.id=ur.role_id WHERE ur.user_id=u.id),
      'grants',(SELECT COUNT(*) FROM professional_authorizations g WHERE g.user_id=u.id),
      'validGrants',(SELECT COUNT(*) FROM professional_authorizations g JOIN professional_domains d ON d.id=g.domain_id WHERE g.user_id=u.id AND g.status='ACTIVE' AND d.active=1 AND u.status='ACTIVE' AND g.starts_at<=UTC_TIMESTAMP(3) AND g.expires_at>UTC_TIMESTAMP(3)),
      'source',(SELECT COUNT(*) FROM review_tasks t WHERE t.reviewer_id=u.id AND t.document_id IS NOT NULL AND t.status IN ('APPROVED','REJECTED')),
      'knowledge',(SELECT COUNT(*) FROM review_tasks t LEFT JOIN content_revisions v ON v.id=t.revision_id LEFT JOIN content_resources r ON r.id=v.resource_id WHERE t.reviewer_id=u.id AND (t.proposal_id IS NOT NULL OR r.resource_type='KNOWLEDGE') AND t.status IN ('APPROVED','REJECTED')),
      'article',(SELECT COUNT(*) FROM review_tasks t JOIN content_revisions v ON v.id=t.revision_id JOIN content_resources r ON r.id=v.resource_id WHERE t.reviewer_id=u.id AND r.resource_type='ARTICLE' AND t.status IN ('APPROVED','REJECTED')),
      'science',(SELECT COUNT(*) FROM review_tasks t WHERE t.reviewer_id=u.id AND t.science_revision_id IS NOT NULL AND t.status IN ('APPROVED','REJECTED'))) FROM sys_users u ORDER BY u.id""")
    queries.append("""SELECT JSON_OBJECT('kind','grant','id',g.id,'user',g.user_id,'domain',g.domain_id,'operation',g.operation,'status',g.status,'starts',g.starts_at,'expires',g.expires_at,'verifiedBy',g.verified_by,'version',g.lock_version,'materialHash',SHA2(g.evidence,256)) FROM professional_authorizations g ORDER BY g.id""")
    queries.append("""SELECT JSON_OBJECT('kind','source','id',d.id,'file',d.file_id,'owner',d.submitted_by,'parent',d.parent_document_id,'type',d.source_type,'reviewState',d.review_state,'availability',d.availability,'edition',d.active_reading_edition_id,'reviewedEdition',d.reviewed_reading_edition_id,'approvedUse',d.approved_use,'rights',d.rights_status,'license',d.license_type,'read',d.public_reading_allowed,'download',d.public_download_allowed,'quote',d.quote_display_allowed,'rag',d.rag_use_allowed,'evidence',(SELECT COUNT(*) FROM revision_evidence e WHERE e.document_id=d.id),'reviews',(SELECT COUNT(*) FROM review_tasks t WHERE t.document_id=d.id),'scienceIds',(SELECT GROUP_CONCAT(DISTINCT v.resource_id ORDER BY v.resource_id SEPARATOR ',') FROM science_revisions v WHERE v.file_id=d.file_id)) FROM source_documents d ORDER BY d.id""")
    queries.append("""SELECT JSON_OBJECT('kind','review','id',t.id,'target',CASE WHEN t.science_revision_id IS NOT NULL THEN CONCAT('SCIENCE_',COALESCE(t.science_review_type,'')) WHEN t.document_id IS NOT NULL THEN 'SOURCE' WHEN t.proposal_id IS NOT NULL THEN 'PROPOSAL' ELSE COALESCE(r.resource_type,'UNKNOWN') END,'document',t.document_id,'revision',t.revision_id,'proposal',t.proposal_id,'scienceRevision',t.science_revision_id,'submitter',t.submitted_by,'reviewer',t.reviewer_id,'status',t.status,'version',t.lock_version,'reviewedAt',t.reviewed_at,'noteHash',SHA2(COALESCE(t.review_note,''),256),'snapshotHash',SHA2(COALESCE(CAST(t.authorization_snapshot AS CHAR),''),256)) FROM review_tasks t LEFT JOIN content_revisions v ON v.id=t.revision_id LEFT JOIN content_resources r ON r.id=v.resource_id ORDER BY t.id""")
    queries.append('COMMIT')
    return [json.loads(line) for line in sql(Path('D:/develop/mysql8.0/bin'),state,';\n'.join(queries)+';').splitlines()]


def render(rows):
    groups={kind:[row for row in rows if row['kind']==kind] for kind in ['role','account','grant','source','review']}
    lines=['## 自动生成的待核实草案（只读快照）','',
           '生成时间：'+datetime.now(timezone.utc).isoformat()+'。实际数据库字段与ID为依据，不含用户名、昵称、文件名、标题、正文、密码、token或核验材料原文。',
           '现角色和历史参与仅为履职线索，不证明职责任命或专业资质。所有建议尚未授权；人工核实后的决定应维护在自动区之外。','',
           '数量：'+', '.join(kind+'='+str(len(items)) for kind,items in groups.items())+'。','',
           '### 角色与现有权限（不增删）','','|角色ID|代码|现有权限码|','|---|---|---|']
    for row in groups['role']:lines.append('| '+' | '.join(map(cell,[row['id'],row['code'],row['permissions']]))+' |')
    lines+=['','### 逐账号核实','','专业列为状态/时间/目录有效记录数与总数，不等于具备任一对象的审核权；仍须权限码、目标领域、当前状态和本人回避。历史列依次为来源/知识及提案/ARTICLE/科普的已完成审核次数。','',
            '|账号ID|状态|现角色|时间状态有效/总专业记录|历史完成次数|建议映射（不是授权）|待人工确认|','|---|---|---|---|---|---|---|']
    lines += [render_account(row) for row in groups['account']]
    lines+=['','### 逐专业授权核实','','材料仅列摘要；现有记录不等于本轮已核验，禁止据此自动扩领域或延长期限。','',
            '|授权ID|账号ID|领域ID|操作|状态|起止时间UTC|核验人ID|版本|材料SHA256|待确认|','|---|---|---|---|---|---|---|---|---|---|']
    for row in groups['grant']:lines.append('| '+' | '.join(map(cell,[row['id'],'U-'+str(row['user']),row['domain'],row['operation'],row['status'],str(row['starts'])+' / '+str(row['expires']),row['verifiedBy'],row['version'],row['materialHash'],'资质、材料、操作、领域、期限及回避；未授权新增']))+' |')
    lines+=['','### 逐来源用途核实','','来源approved_use是来源内部引用准入，不等于科普用途；RAG列只是已存许可标记，不代表已进入RAG检索。共享科普ID仅说明文件关系，不代表源记录应该迁移或已获独立审核。','',
            '|来源ID|提交人/父来源|文件ID|类型|审核/有效状态|当前/已审阅读ID|来源准入用途|版权类型/状态|读/下载/引用/RAG标记|证据/审核数|共文件科普ID|建议与待确认|','|---|---|---|---|---|---|---|---|---|---|---|---|']
    for row in groups['source']:
        lines.append('| '+' | '.join(map(cell,[row['id'],str(row['owner'])+'/'+str(row['parent']),row['file'],row['type'],row['reviewState']+'/'+row['availability'],str(row['edition'])+'/'+str(row['reviewedEdition']),row['approvedUse'],str(row['license'])+'/'+str(row['rights']),'/'.join(str(row[k]) for k in ['read','download','quote','rag']),str(row['evidence'])+'/'+str(row['reviews']),row['scienceIds'],source_proposal(row)['candidate']+'；版权/实际用途/责任人待核，不自动发布或RAG']))+' |')
    lines+=['','### 历史审核关联与摘要','','保留原审核人、结论、目标和版本；意见及专业快照只列SHA256，不复制原文。','',
            '|任务ID|目标类型|来源/修订/提案/科普修订ID|提交人/审核人ID|状态/版本|决定时间UTC|意见SHA256|专业快照SHA256|','|---|---|---|---|---|---|---|---|']
    for row in groups['review']:lines.append('| '+' | '.join(map(cell,[row['id'],row['target'],'/'.join(str(row[k]) for k in ['document','revision','proposal','scienceRevision']),str(row['submitter'])+'/'+str(row['reviewer']),row['status']+'/'+str(row['version']),row['reviewedAt'],row['noteHash'],row['snapshotHash']]))+' |')
    return '\n'.join(lines)+'\n'


def main():
    content=TARGET.read_text(encoding='utf-8-sig')
    body=render(collect())
    pattern=r'<!-- P6-AUTO-BEGIN sha256=([a-f0-9]{64}) -->\n(.*?)<!-- P6-AUTO-END -->'
    old=re.search(pattern,content,re.S)
    if old and hashlib.sha256(old.group(2).encode()).hexdigest()!=old.group(1):
        raise ValueError('Generated draft was edited manually; refusing to overwrite verification work')
    block='<!-- P6-AUTO-BEGIN sha256='+hashlib.sha256(body.encode()).hexdigest()+' -->\n'+body+'<!-- P6-AUTO-END -->'
    result=content[:old.start()]+block+content[old.end():] if old else content.rstrip()+'\n\n'+block+'\n'
    TARGET.write_text(result,encoding='utf-8')
    print('Updated sanitized pending-verification draft: '+str(TARGET))


if __name__=='__main__':main()
