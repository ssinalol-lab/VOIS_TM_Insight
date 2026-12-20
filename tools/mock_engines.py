# 파이프라인 연동 시험용 가짜 엔진 (PVo STT job API + sLLM generate). 실제 평가 결과로 쓰지 않음.
import json, re, uuid, http.server, sys
JOBS={}
class H(http.server.BaseHTTPRequestHandler):
    def log_message(self,*a): pass
    def _j(self,c,o):
        b=json.dumps(o,ensure_ascii=False).encode(); self.send_response(c)
        self.send_header('Content-Type','application/json'); self.send_header('Content-Length',str(len(b))); self.end_headers(); self.wfile.write(b)
    def do_POST(self):
        n=int(self.headers.get('Content-Length',0)); body=self.rfile.read(n)
        if self.path=='/api/v1/stt/jobs':
            m=re.search(rb'name="options".*?\r\n\r\n(\{.*?\})\r\n',body,re.S); opt=json.loads(m.group(1))
            jid='stt-'+uuid.uuid4().hex[:8]; JOBS[jid]={'opt':opt,'polls':0,'wavlen':len(body)}
            return self._j(200,{'job_id':jid,'status':'queued'})
        if self.path=='/v1/generate':
            p=json.loads(body)['prompt']; out=p[p.index('[출력]'):]
            items=[]
            for im in re.finditer(r'\{"id":"([^"]+)","checks":\[(.*?)\],"conf":0\}',out):
                items.append({'id':im.group(1),'conf':80,'checks':[{'id':c,'v':'Y','ev':[0],'note':'mock'} for c in re.findall(r'\{"id":"([^"]+)","v"',im.group(2))]})
            r={'items':items,'pii':[],'summary':'mock 요약','outcome':'보류','reason':'mock','risks':[],'coach':[],'conf':80,
               'cust':{'persona':'mock','interest':['보장'],'pain':[],'objection':[],'drop':{'i':-1,'why':''}},
               'ans':{'prod':'미확인','prem':'미확인','disc':'미확인','pi':'미확인','mk':'미확인','ev':{}},'fut':{'kind':'계약','lv':'mid','why':'mock'}}
            return self._j(200,{'text':'```json\n'+json.dumps(r,ensure_ascii=False)+'\n```'})
        self._j(404,{})
    def do_GET(self):
        jid=self.path.rsplit('/',1)[-1]; j=JOBS.get(jid)
        if not j: return self._j(404,{'status':'failed','error':'no job'})
        j['polls']+=1
        if j['polls']<2: return self._j(200,{'job_id':jid,'status':'running'})
        if j['opt']['diarization']:
            seg=[{'start':0.2,'end':3.1,'speaker':'S2','text':'안녕하세요 AIG손해보험 상담사 김민수입니다 고객님'},
                 {'start':3.3,'end':5.0,'speaker':'S1','text':'네 안녕하세요 010-1234-5678 로 연락 주셨죠'},
                 {'start':5.2,'end':9.0,'speaker':'S2','text':'네 고객님 오늘은 상해보험 보장 안내드리려고 연락드렸습니다'}]
        else:
            seg=[{'start':0.2+i*2,'end':1.8+i*2,'speaker':'','text':'채널 발화 시험 문장 번호 %d 입니다 고객님'%i} for i in range(3)]
        self._j(200,{'job_id':jid,'status':'done','segments':seg})
http.server.ThreadingHTTPServer(('127.0.0.1',int(sys.argv[1])),H).serve_forever()
