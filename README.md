# VOIS# TM Insight (React + Spring Boot 전환)

- `backend/` Spring Boot 3.4 / Java 21 / PostgreSQL / Flyway. 녹취 수신 API, 저장소(DB↔S3), 시드 적재
- `docs/` DB 설계, 테이블 명세서(xlsx), ERD(mermaid)
- `tools/` 스키마/시드/명세서 생성 스크립트 (schema_def.py 하나를 고치면 SQL, 명세서, ERD를 다시 만듦)
- `frontend/` React (다음 단계)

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
