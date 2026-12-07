#!/usr/bin/env python3
"""No sockets, production credentials or persistent data: PostgreSQL standalone verification."""
import pathlib,subprocess,tempfile,re,textwrap
ROOT=pathlib.Path(__file__).resolve().parents[1]
PG=pathlib.Path('/usr/lib/postgresql/16/bin')
checks=r"""
INSERT INTO employees(id,employee_number,full_name,email,password_hash,role,is_active) VALUES
('00000000-0000-0000-0000-000000000001','ENT-DEMO-A','Synthetic Admin','admin@enterprise.example.test','not-a-password','ADMIN',true),
('00000000-0000-0000-0000-000000000002','ENT-DEMO-B','Synthetic Employee','employee@enterprise.example.test','not-a-password','EMPLOYEE',true);
CREATE ROLE enterprise_check NOSUPERUSER NOBYPASSRLS;
GRANT USAGE ON SCHEMA enterprise_private TO enterprise_check;
GRANT ALL ON ALL TABLES IN SCHEMA enterprise_private TO enterprise_check;
GRANT ALL ON ALL SEQUENCES IN SCHEMA enterprise_private TO enterprise_check;
ALTER TABLE enterprise_private.notification OWNER TO enterprise_check;
ALTER TABLE enterprise_private.notification_preferences OWNER TO enterprise_check;
SET ROLE enterprise_check;
SELECT set_config('enterprise.publisher','true',false);
SELECT set_config('enterprise.recipient','00000000-0000-0000-0000-000000000001',false);
INSERT INTO enterprise_private.notification(recipient_id,type,title,message,priority,module,destination,event_key) VALUES
('00000000-0000-0000-0000-000000000001','GENERAL','Synthetic notification','No confidential content','NORMAL','GENERAL','/notifications','synthetic-event');
SELECT set_config('enterprise.recipient','00000000-0000-0000-0000-000000000002',false);
INSERT INTO enterprise_private.notification(recipient_id,type,title,message,priority,module,destination,event_key) VALUES
('00000000-0000-0000-0000-000000000002','GENERAL','Other recipient','Private to other recipient','NORMAL','GENERAL','/notifications','synthetic-event');
SELECT set_config('enterprise.recipient','00000000-0000-0000-0000-000000000001',false);
INSERT INTO enterprise_private.notification(recipient_id,type,title,message,priority,module,destination,event_key) VALUES
('00000000-0000-0000-0000-000000000001','GENERAL','Repeated event','Should not duplicate','NORMAL','GENERAL','/notifications','synthetic-event') ON CONFLICT(recipient_id,event_key) DO NOTHING;
SELECT set_config('enterprise.publisher','false',false);
SELECT set_config('enterprise.recipient','',false);
DO $$ BEGIN IF (SELECT count(*) FROM enterprise_private.notification)<>0 THEN RAISE EXCEPTION 'Unscoped owner bypasses forced notification RLS';END IF;END $$;
SELECT set_config('enterprise.recipient','00000000-0000-0000-0000-000000000001',false);
DO $$ BEGIN IF (SELECT count(*) FROM enterprise_private.notification)<>1 THEN RAISE EXCEPTION 'Recipient isolation or event deduplication failed';END IF;END $$;
UPDATE enterprise_private.notification SET read_at=now() WHERE recipient_id='00000000-0000-0000-0000-000000000002';
INSERT INTO enterprise_private.notification_preferences(employee_id) VALUES('00000000-0000-0000-0000-000000000001');
DO $$ DECLARE blocked boolean:=false;BEGIN
 BEGIN UPDATE enterprise_private.notification_preferences SET volume=2;EXCEPTION WHEN check_violation THEN blocked:=true;END;
 IF NOT blocked THEN RAISE EXCEPTION 'Invalid volume accepted';END IF;
END $$;
SELECT set_config('enterprise.recipient','00000000-0000-0000-0000-000000000002',false);
DO $$ BEGIN IF EXISTS(SELECT FROM enterprise_private.notification WHERE read_at IS NOT NULL) OR EXISTS(SELECT FROM enterprise_private.notification_preferences) THEN RAISE EXCEPTION 'Cross-user read/preference modification allowed';END IF;END $$;
RESET ROLE;
DO $$ BEGIN
 IF EXISTS(select from pg_namespace n, lateral aclexplode(coalesce(n.nspacl,acldefault('n',n.nspowner))) a where n.nspname='enterprise_private' and a.grantee=0 and a.privilege_type='USAGE') THEN RAISE EXCEPTION 'Private schema publicly accessible';END IF;
END $$;
DO $$
DECLARE vacancy_id uuid; candidate_id uuid := gen_random_uuid(); second_id uuid := gen_random_uuid();
BEGIN
 INSERT INTO enterprise_private.vacancy (title,subsidiary,status,opens_at,closes_at,description,responsibilities,requirements,qualifications,employment_type,location,experience,created_by)
 VALUES ('Synthetic role','ADESA Energy','PUBLISHED',now(),now()+interval '1 day','Fixture','Fixture','Fixture','Fixture','Full time','Fixture','Fixture','00000000-0000-0000-0000-000000000001')
 RETURNING id INTO vacancy_id;
 INSERT INTO enterprise_private.candidate (id,reference,vacancy_id,first_name,last_name,email,phone,location,qualification,experience,cover_letter,answers,privacy_wording,privacy_version,privacy_accepted_at,cv_name,cv_type,cv_bytes,cv_sha256)
 VALUES
 (candidate_id,'REC-FIRST',vacancy_id,'Synthetic','Candidate','first@enterprise.example.test','000','Fixture','Fixture',0,'Fixture','{}','Fixture','test',now(),'test.pdf','application/pdf','\x00',repeat('0',64)),
 (second_id,'REC-SECOND',vacancy_id,'Synthetic','Candidate','second@enterprise.example.test','000','Fixture','Fixture',0,'Fixture','{}','Fixture','test',now(),'test.pdf','application/pdf','\x00',repeat('0',64));
 UPDATE enterprise_private.candidate SET scan_retry_after=now()+interval '5 minutes' WHERE id=candidate_id;
 IF (SELECT count(*) FROM enterprise_private.candidate WHERE scan_status='QUARANTINED' AND scan_retry_after<=now())<>1 THEN
  RAISE EXCEPTION 'A quarantined CV awaiting retry blocks the scan queue';
 END IF;
 INSERT INTO enterprise_private.mail_outbox (event_key,recipient,candidate_id,subject,body)
 VALUES ('synthetic-application','first@enterprise.example.test',candidate_id,'Fixture','Fixture'),
 ('synthetic-application','first@enterprise.example.test',candidate_id,'Fixture','Fixture')
 ON CONFLICT (event_key,recipient) DO NOTHING;
 IF (SELECT count(*) FROM enterprise_private.mail_outbox WHERE state='PREVIEW')<>1 THEN
  RAISE EXCEPTION 'Duplicate mail event or delivery state violation';
 END IF;
END $$;
SELECT 'ENTERPRISE_SQL_CHECKS_PASSED';
"""
with tempfile.TemporaryDirectory(prefix='adesa-enterprise-sql-') as directory:
 subprocess.run([str(PG/'initdb'),'-D',directory,'-U','enterprise_migration_check','-A','trust'],capture_output=True,check=True)
 prelude="DO $$ DECLARE generated oid;BEGIN LOOP generated:=lo_create(0);PERFORM lo_unlink(generated);EXIT WHEN generated>=16384;END LOOP;END $$;\n"
 migrations=sorted((ROOT/'backend/src/main/resources/db/migration').glob('V*__*.sql'),key=lambda p:tuple(map(int, p.name.split('__')[0][1:].split('_'))))
 bridge=(ROOT/'backend/src/main/java/com/adesa/attendance/enterprise/ExistingNotificationBridge.java').read_text()
 extra='\n'.join('EXPLAIN '+query+';' for query in re.findall(r'bridge\("([^"]+)"\)',bridge))
 inbox=(ROOT/'backend/src/main/java/com/adesa/attendance/enterprise/NotificationCentre.java').read_text()
 authorisation=re.search(r'String authorisation="([^"]+)"',inbox).group(1)
 statements=[]
 for folder in ['enterprise','recruitment']:
  for source in (ROOT/'backend/src/main/java/com/adesa/attendance'/folder).glob('*.java'):
   java=source.read_text()
   short=re.findall(r'"((?:select|insert|update|delete) [^"\n]+)"',java,re.IGNORECASE)
   blocks=[textwrap.dedent(block).strip() for block in re.findall(r'"""(.*?)"""',java,re.DOTALL)]
   for statement in short+[block for block in blocks if re.match(r'^(select|insert|update|delete)\s',block,re.IGNORECASE)]:
    if statement.rstrip().lower().endswith(('where','and','set')):continue
    statements.append(statement.replace('?','NULL'))
 extra+='\n'+'\n'.join('EXPLAIN '+statement+';' for statement in statements)
 extra+="\nEXPLAIN select * from enterprise_private.notification where recipient_id='00000000-0000-0000-0000-000000000001'"+authorisation+';'
 sql=prelude+'\n'.join(p.read_text() for p in migrations)+'\n'+checks+'\n'+extra
 sql='\n'.join(line for line in sql.splitlines() if line.strip())+'\n\n'
 result=subprocess.run([str(PG/'postgres'),'--single','-j','-D',directory,'postgres'],input=sql,text=True,capture_output=True)
 output=result.stdout+result.stderr
 if result.returncode or 'ERROR:' in output or 'ENTERPRISE_SQL_CHECKS_PASSED' not in output:print(output);raise SystemExit(1)
 print(f'PASS: {len(migrations)} migrations and {len(statements)} source SQL statements, forced recipient RLS, event and mail deduplication, scan retry eligibility, read ownership and preference isolation.')
