# VOIS# TM Insight DB 설계 v2

React(화면) + Spring Boot(API/배치) 전환용 DB 설계입니다. PostgreSQL 15 이상 기준이며, 실제 PostgreSQL 16에서 생성, 시드 적재, 수신 API를 검증했습니다.

## 설계 원칙

1. **콜 중심 연결:** 모든 업무 데이터(녹취, 전사, AI 평가, 조정, 재평가, 코칭, 사례, 알림)는 `tb_call.call_id`로 이어집니다. 화면 사이 연동은 이 키 하나로 됩니다.
2. **수신 경로 하나:** 연동 GW, 화면 업로드, 시드 적재가 모두 같은 수신 서비스(`IngestService`)를 거쳐 같은 형식으로 저장됩니다.
3. **저장소 분리:** 녹취 메타는 `tb_media_object`, 본문은 저장소에 둡니다. 지금은 DB(`tb_media_blob`)에 넣고, S3로 옮길 때는 설정 `vois.storage.type=s3`만 바꿉니다. 저장 키 규칙은 같습니다 (`calls/yyyy/MM/dd/{call_id}/original.{fmt}`).
4. **목업과 실데이터 공존:** `data_src`로 구분합니다 (SEED 시연 대본 콜, MOCK 화면 예시 콜, GW/UPLOAD/LIVE 실제 콜). 스코어/팀/대시보드 뷰는 목업 기준값(`tb_agent_stat`, 상담사당 20건 가정)에 실제 AI 평가 점수를 더해 계산합니다.
5. **평가 결과는 만들지 않음:** 시드에 AI 평가를 넣지 않습니다. 시연 콜도 AI를 실행해야 `tb_ai_eval`이 생깁니다. AI 원판정은 보존하고, 사람 조정은 `tb_qa_adjust` 이력으로 쌓은 뒤 `tb_call.score`(캐시)를 다시 계산합니다.
6. **유연한 AI 결과:** 엔진/모델이 바뀌어도 되도록 판정과 점수는 정규 컬럼, 엔진 원응답은 `jsonb`(`raw`)에 둡니다.

## 영역별 테이블 (49개)

| 영역 | 테이블 | 수 |
| --- | --- | --- |
| 조직/사용자 | center, team, agent, app_user | 4 |
| 기준 정보 | product, rubric, rubric_item, rubric_check, script, script_section, banword, kms_doc, setting | 9 |
| 콜/녹취 | call, media_object, media_blob, recording, utterance, stt_job | 6 |
| 배치 수신 | ingest_job, ingest_job_log, batch_schedule, batch_schedule_hist, transfer | 5 |
| AI 평가/QA | ai_eval, ai_eval_check, qa_adjust, qa_review, cust_profile, call_reason, qa_calib | 7 |
| 이의/재평가 | appeal, appeal_hist, eval_ack, self_eval | 4 |
| 코칭 | daily_coaching, coaching, coach_qa, kdb_case, tutor_session | 5 |
| 분석 | agent_stat, analysis_run | 2 |
| 실시간 | live_alert | 1 |
| 보장분석 | customer, cov_consent, cov_snapshot, cov_link | 4 |
| 공통 | api_call_log, audit_log | 2 |

뷰: `v_agent_qa`(상담사 QA 합산), `v_review_queue`(검증 대기), `v_team_stat`(팀 현황).

## 녹취 수신 흐름

1. `POST /api/v1/ingest/recordings` (multipart `file` + `meta` JSON, 헤더 `X-GW-Key`)
2. 송신 체크섬 대조 → 같은 파일 재전송이면 기존 작업 반환(멱등)
3. 헤더로 포맷/코덱/샘플레이트/채널 판별 (wav PCM/A-law/μ-law, mp3, m4a, ogg, flac, webm, amr, wma)
4. `tb_call` 생성(없을 때) → `tb_media_object` → 저장소 본문 → `tb_recording`(ORIGINAL) → `tb_ingest_job`(RECEIVED, 우선순위 청약 1 / 고령자 2 / 일반 5)
5. 스케줄러(다음 단계 구현)가 `tb_ingest_job`을 우선순위 순으로 꺼내 정규화(NORM_TX/RX/MONO 추가 저장) → STT(`tb_utterance`) → 마스킹 → AI QA(`tb_ai_eval*`) → 검증 대기

## 시드 데이터

- Flyway `V2__seed.sql`: 센터 7, 팀 14, 상담사 145, 사용자 168, 상품 4, 평가 기준 2(청약/미청약, 항목 15, 체크 포인트), 스크립트 4, 금지어 7, 지식 18, 가상 고객 5, 성과 기준값 145, 콜 132(시연 대본 8 + 목업 124), 전사 203문장, 배치 스케줄 기본값
- `SeedAudioLoader`: 기동 시 C1~C8 mp3를 수신 서비스로 적재 (이미 있으면 건너뜀)
