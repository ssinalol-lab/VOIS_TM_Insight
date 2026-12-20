# VOIS# TM Insight (React + Spring Boot 전환)

- `backend/` Spring Boot 3.4 / Java 21 / PostgreSQL / Flyway. 녹취 수신 API, 저장소(DB↔S3), 시드 적재
- `docs/` DB 설계, 테이블 명세서(xlsx), ERD(mermaid)
- `tools/` 스키마/시드/명세서 생성 스크립트 (schema_def.py 하나를 고치면 SQL, 명세서, ERD를 다시 만듦)
- `frontend/` React (다음 단계)


## 내 PC에서 실행 (Windows / Mac)

**방법 1. Docker (권장, 설치 프로그램 2개)**

1. [Docker Desktop](https://www.docker.com/products/docker-desktop/)과 [Git](https://git-scm.com/download/win)을 설치하고 Docker Desktop을 실행해 둡니다.
2. PowerShell에서:
   ```powershell
   git clone https://github.com/ssinalol-lab/VOIS_TM_Insight.git
   cd VOIS_TM_Insight
   copy .env.example .env
   docker compose up -d --build
   ```
3. 처음 빌드는 몇 분 걸립니다. 끝나면 브라우저에서 http://localhost:8080 → 로그인 화면에서 역할을 골라 들어갑니다.

- 엔진이 없으면 녹취는 수신만 되고 STT/AI 단계는 '보류'로 기다립니다. 흐름 전체를 보려면 `.env`에서 '시험용 가짜 엔진' 4줄의 `#`을 지우고 `docker compose --profile mock up -d --build` 로 실행합니다 (가짜 결과이므로 시연용 평가로 쓰지 않음).
- Claude: `.env`에 `LLM_ENGINE=claude`, `ANTHROPIC_API_KEY=...` / Gemma(vLLM): `LLM_ENGINE=vllm`, `VLLM_URL=...`, `LLM_QA_SPLIT=item`. 바꾼 뒤 `docker compose up -d`.
- 끄기: `docker compose down` (DB까지 지우려면 `docker compose down -v`). 최신 코드 받기: `git pull` 후 `docker compose up -d --build`.

**방법 2. 직접 설치 (개발용)**: JDK 21, Maven 3.9, Node.js 22, PostgreSQL 16, ffmpeg 설치 → DB `vois` 생성 →
`cd backend && mvn -DskipTests package && java -jar target/vois-tm-insight-0.1.0.jar` (환경 변수 `DB_URL=jdbc:postgresql://localhost:5432/vois`, `DB_USER`, `DB_PASSWORD`) → 다른 창에서 `cd frontend && npm install && npm run dev` → http://localhost:5173

## 실행

```bash
createdb vois
cd backend && mvn package -DskipTests
DB_URL=jdbc:postgresql://localhost:5432/vois DB_USER=vois DB_PASSWORD=... GW_API_KEY=... java -jar target/vois-tm-insight-0.1.0.jar
```

기동하면 Flyway가 스키마와 시드를 만들고, 목업 녹취 C1~C8을 DB에 적재합니다.

## 녹취 수신 (연동 GW)

```bash
curl -H 'X-GW-Key: $GW_API_KEY' \
  -F 'file=@call.wav' \
  -F 'meta={"srcCallId":"REC-20261221-000123","agentId":"A12","prodCd":"cancer","callType":"SUB","policyNo":"P2026-0001","callStartAt":"2026-12-21T09:10:00+09:00","custAge":67,"channel":"GW"};type=application/json' \
  http://localhost:8080/api/v1/ingest/recordings
```

- 202 수신, 200 같은 파일 재전송(기존 작업 반환), 401 연동 키 오류, 415 미지원 형식, 422 체크섬 불일치
- `GET /api/v1/ingest/jobs/{jobId}` 작업 상태와 단계 이력
- `GET /api/v1/calls/{callId}/recordings/original/content` 녹취 재생

## S3로 전환

`STORAGE_TYPE=s3 S3_BUCKET=... S3_REGION=ap-northeast-2` (MinIO 등은 `S3_ENDPOINT`). 이미 DB에 있는 녹취는 `tb_media_object`의 키 그대로 S3에 복사하고 `storage_type`만 바꾸면 됩니다(이관 도구는 다음 단계).

## 수신 이후 처리 (배치 파이프라인)

수신 큐(`tb_ingest_job`)에 쌓인 작업을 스케줄러가 `tb_batch_schedule` 설정에 따라 처리합니다.

```
RECEIVED → 입력 판단(스테레오/모노, 상관도/무음 채널) → ffmpeg 8kHz/16-bit 정규화(스테레오는 TX/RX 분리 저장)
        → STT(스테레오: 채널별 / 모노: 화자 분리, PVo STT job API) → 마스킹 + 발화 속도 → AI QA(LLM) → DONE(검증 대기)
실패 → RETRY(재시도 간격 × 횟수) → 재시도 초과 시 FAILED(실패 목록)
엔진 미설정 → HOLD (엔진이 연결되면 자동으로 다시 처리)
```

- 야간 정기 배치 시간대: 동시 `par_night` 건씩 대기 작업이 없을 때까지 처리
- 수시 처리 시간대: `micro_every_min` 분마다 동시 `par_day` 건 처리
- 청약/고령자 우선, 일시 정지, 휴일 건너뜀, 수동 실행. 여러 서버로 늘려도 `FOR UPDATE SKIP LOCKED`로 중복 처리 없음
- 이미 전사가 있는 시연 콜(C1~C7)은 STT를 건너뛰고 AI QA만 합니다. 통화 중 콜(LIVE)은 배치 대상이 아닙니다.

| 환경 변수 | 값 |
|---|---|
| `STT_ENGINE` / `STT_BASE_URL` / `STT_TENANT` | `pvo` + PVo STT 주소 (없으면 STT 단계 HOLD) |
| `LLM_ENGINE` | `claude` (ANTHROPIC_API_KEY 필요, 모델 `LLM_MODEL` 기본 claude-opus-5-5) / `vllm` (구축형 자체 LLM) / `sllm` (`SLLM_URL`, POST /v1/generate) / `none` |
| `VLLM_URL` / `VLLM_MODEL` / `VLLM_API_KEY` | vLLM 등 OpenAI 호환 서버 (POST /v1/chat/completions, JSON 강제 출력). 기본 모델 `google/gemma-4-26B-A4B-it` |
| `LLM_QA_SPLIT` | `none` 한 번에 / `item` 평가 항목별로 나눠 호출 후 합침 (작은 자체 LLM 권장) |
| `FFMPEG` | ffmpeg 경로 (ffprobe는 같은 폴더) |

### 배치 스케줄 API (화면: 시스템 관리 > 배치 스케줄)

| API | 설명 |
|---|---|
| `GET /api/v1/batch/schedule` | 설정 + 변경 이력 |
| `PUT /api/v1/batch/schedule` | `{changes:{par_day:2,...}, reason}` 시스템 관리자만, 사유 필수, 이력/감사 로그 |
| `POST /api/v1/batch/pause`, `/resume` | 일시 정지 / 재개 (사유 필수) |
| `POST /api/v1/batch/run` | 수동 실행 (시간대와 관계없이 대기 작업 처리) |
| `GET /api/v1/batch/queue` | 상태별 건수 + 최근 작업 |
| `POST /api/v1/batch/jobs/{jobId}/retry` | 실패/보류 작업 다시 넣기 |

인증 연동 전까지 사용자/역할은 `X-User`, `X-Role` 헤더로 받습니다 (SSO 연동 시 토큰으로 교체).

### 엔진 없이 연동 시험

`tools/mock_engines.py`는 PVo STT job API와 sLLM 형식만 흉내 내는 시험용 서버입니다. 결과는 실제 평가가 아니므로 시연 DB에 쓰지 마세요.

```bash
python3 tools/mock_engines.py 9901 &
STT_ENGINE=pvo STT_BASE_URL=http://127.0.0.1:9901 LLM_ENGINE=sllm SLLM_URL=http://127.0.0.1:9901 \
  DB_URL=jdbc:postgresql://localhost:5432/vois GW_API_KEY=testkey java -jar backend/target/vois-tm-insight-0.1.0.jar
```

## 구축형 자체 LLM (예: Gemma 4 26B)

화면과 DB는 엔진과 무관하고, 모든 AI 기능(QA 분석, AI Tutor, 데일리 코칭, 보장분석 설명, 실시간 추천)이 같은 LLM 어댑터를 씁니다.

```bash
# 예: vLLM 서버
vllm serve google/gemma-4-26B-A4B-it --max-model-len 32768
LLM_ENGINE=vllm VLLM_URL=http://llm-host:8000 LLM_QA_SPLIT=item java -jar ...
```

**LLM 비교** 화면(`/llm`, QA/시스템 관리자): 같은 콜을 두 엔진(예: claude vs vllm)으로 판정해 체크 포인트 일치율, 중대 항목 일치율, 평균 점수 차이를 냅니다. 검증 확정 콜은 사람이 확정한 판정을 정답으로 두고 엔진별 정답 일치율도 계산합니다. 결과는 `tb_llm_compare`에만 저장됩니다. 비교하려면 두 엔진을 함께 설정합니다 (claude는 ANTHROPIC_API_KEY, vllm은 VLLM_URL).

## 웹 화면 (React, `frontend/`)

Vite + React 19 + TypeScript. 역할별 메뉴(QA/센터장/팀장/상담사/협력사/시스템 관리자).

| 화면 | 내용 |
|---|---|
| 로그인 | 역할 → 센터 → 팀 → 사용자 (SSO/MFA 연동 전 시연용) |
| 대시보드 / 스코어 | 목업 표시값 + 실제 AI 평가 합산, 위험 이슈, 점수 분포, 팀 현황 / 상담사 QA(+실제 평가 수), 전환/철회/유지/후속 계약율 |
| 검증 대기 / 검증 | 실제 분석 콜 먼저 / 녹취 재생 + 전사 동기화, 체크 포인트별 AI 판정과 근거, 평가자 조정(사유 필수), 확정 |
| 내 상담이력 | 상담사 본인 콜, 기준 점수 미달 표시, 콜 상세에서 평가 확인 또는 '이의 있음: 재평가 요청' |
| 재평가 요청 | 상담사 요청 → 팀장 재평가(3일) → 반려 시 QA 재평가 1회(5일, 최종), 반영 시 점수 재계산 |
| 데일리 코칭 | 전날까지의 AI 평가(조정 반영)로 AI 작성, 상담사 확인 |
| AI Tutor | 시나리오 생성(상품 기준 + 승인된 우수 사례) → 고객 역할 대화(텍스트/브라우저 음성) → 평가 |
| 보장분석 | 조회 동의 → 마이데이터 게이트웨이(지금은 가상 응답 `MockMydataGateway`) → 공백 계산(규칙) → AI 설명/제안(해지 권유 금지) → 셀프 URL 7일, 만기/갱신 알림 |
| 실시간 상담 (2단계) | 통화 중 콜 전사를 실제 시간 순서로 재생, 필수 안내 점검/금지어 알림(규칙), 추천 지식/멘트(AI, 아래로 누적), 종료 시 AI QA |
| 녹취 파일 분석 / 배치 스케줄 / LLM 비교 | 업로드 → 같은 큐 / 스케줄 설정 / 엔진 비교 |

```bash
cd frontend && npm install
npm run dev          # http://localhost:5173 , /api 는 localhost:8080 으로 전달
npm run build        # dist/ → backend/src/main/resources/static 에 복사하면 Spring Boot 한 서버로 서비스
```

화면용 API(`/api/v1`): login, review-queue, calls/{id}(evaluate/adjust/review/ack), agents, uploads, dashboard, scores, appeals, coaching/daily, tutor/sessions, coverage, live, kms, llm/compare.
