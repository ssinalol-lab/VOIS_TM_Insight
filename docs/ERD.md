# VOIS# TM Insight ERD (v2)

영역별로 나눠 그렸습니다. 모든 업무 데이터는 `tb_call.call_id`를 중심으로 연결됩니다.

## 조직/사용자

```mermaid
erDiagram
  tb_center {
    varchar_20 center_id PK
    varchar_100 center_nm
    varchar_10 center_kind
    varchar_10 rec_layout
    smallint phase
    boolean use_yn
    timestamptz created_at
  }
  tb_team {
    varchar_30 team_id PK
    varchar_20 center_id FK
    varchar_100 team_nm
    varchar_50 leader_user_id
    boolean use_yn
    timestamptz created_at
  }
  tb_agent {
    varchar_20 agent_id PK
    varchar_30 team_id FK
    int agent_no
    varchar_50 display_nm
    varchar_50 real_nm_masked
    smallint career_yrs
    varchar_10 status
    varchar_10 data_src
    timestamptz created_at
    timestamptz updated_at
  }
  tb_app_user {
    varchar_50 user_id PK
    varchar_50 user_nm
    varchar_20 role_cd
    varchar_20 center_id FK
    varchar_30 team_id FK
    varchar_20 agent_id FK
    boolean mfa_yn
    timestamptz last_login_at
    boolean use_yn
    timestamptz created_at
  }
  tb_agent ||--o{ tb_app_user : "agent_id"
  tb_center ||--o{ tb_app_user : "center_id"
  tb_center ||--o{ tb_team : "center_id"
  tb_team ||--o{ tb_agent : "team_id"
  tb_team ||--o{ tb_app_user : "team_id"
```

## 기준 정보

```mermaid
erDiagram
  tb_product {
    varchar_20 prod_cd PK
    varchar_100 prod_nm
    varchar_20 prod_grp
    boolean renew_yn
    boolean use_yn
    text prod_fact
  }
  tb_rubric {
    varchar_30 rubric_id PK
    varchar_200 rubric_nm
    varchar_10 call_type
    varchar_20 version
    varchar_10 status
    date valid_from
    timestamptz created_at
  }
  tb_rubric_item {
    varchar_30 rubric_id PK
    varchar_20 item_id PK
    smallint seq
    varchar_200 item_nm
    varchar_100 basis
    boolean critical_yn
    numeric_5_1 max_pts
  }
  tb_rubric_check {
    varchar_30 rubric_id PK
    varchar_20 item_id PK
    varchar_10 check_id PK
    smallint seq
    varchar_300 check_nm
    numeric_5_1 pts
  }
  tb_script {
    varchar_20 script_id PK
    varchar_20 prod_cd FK
    varchar_200 script_nm
    varchar_20 version
    date valid_from
    varchar_10 status
    varchar_200 src_note
    timestamptz created_at
  }
  tb_script_section {
    varchar_20 script_id PK
    smallint seq PK
    varchar_50 section_nm
    varchar_200 topic
    text std_text
  }
  tb_banword {
    bigserial banword_id PK
    varchar_100 word
    varchar_50 category
    int hit_cnt
    varchar_10 status
    varchar_200 suggest_note
    timestamptz created_at
  }
  tb_kms_doc {
    varchar_20 kms_id PK
    varchar_200 title
    varchar_20 src_type
    varchar_20 prod_cd FK
    text body
    varchar_50 engine_doc_id
    timestamptz created_at
  }
  tb_setting {
    varchar_50 setting_key PK
    jsonb setting_val
    timestamptz updated_at
    varchar_50 updated_by
  }
  tb_product ||--o{ tb_kms_doc : "prod_cd"
  tb_product ||--o{ tb_script : "prod_cd"
  tb_rubric ||--o{ tb_rubric_item : "rubric_id"
  tb_script ||--o{ tb_script_section : "script_id"
```

## 콜/녹취

```mermaid
erDiagram
  tb_agent {
    varchar_20 agent_id PK
    varchar_30 team_id FK
    int agent_no
    varchar_50 display_nm
    varchar_50 real_nm_masked
    smallint career_yrs
    varchar_10 status
    varchar_10 data_src
    timestamptz created_at
    timestamptz updated_at
  }
  tb_product {
    varchar_20 prod_cd PK
    varchar_100 prod_nm
    varchar_20 prod_grp
    boolean renew_yn
    boolean use_yn
    text prod_fact
  }
  tb_call {
    varchar_40 call_id PK
    varchar_60 src_call_id
    varchar_10 data_src
    varchar_20 agent_id FK
    varchar_20 prod_cd FK
    varchar_10 call_type
    varchar_30 policy_no
    timestamptz call_start_at
    numeric_8_2 dur_sec
    smallint cust_age
    boolean elder_yn
    varchar_10 rec_layout
    varchar_20 status
    numeric_5_1 score
    varchar_100 risk_nm
    jsonb mock_meta
    timestamptz created_at
    timestamptz updated_at
  }
  tb_media_object {
    uuid media_id PK
    varchar_10 storage_type
    varchar_100 bucket
    varchar_400 object_key
    varchar_50 content_type
    bigint byte_size
    char_64 sha256
    varchar_10 fmt
    varchar_20 codec
    int sample_rate
    smallint channels
    numeric_8_2 duration_sec
    date retain_until
    timestamptz created_at
  }
  tb_media_blob {
    uuid media_id PK
    bytea data
  }
  tb_recording {
    bigserial recording_id PK
    varchar_40 call_id FK
    uuid media_id FK
    varchar_20 rec_role
    jsonb judge
    timestamptz created_at
  }
  tb_utterance {
    varchar_40 call_id PK
    int seq PK
    varchar_10 speaker
    int start_ms
    int end_ms
    text text_masked
    numeric_4_3 stt_conf
    numeric_4_2 syl_rate
  }
  tb_stt_job {
    varchar_60 stt_job_id PK
    varchar_40 call_id FK
    varchar_20 engine
    varchar_10 mode
    varchar_10 status
    timestamptz req_at
    timestamptz done_at
    varchar_500 err_msg
  }
  tb_agent ||--o{ tb_call : "agent_id"
  tb_call ||--o{ tb_recording : "call_id"
  tb_call ||--o{ tb_stt_job : "call_id"
  tb_call ||--o{ tb_utterance : "call_id"
  tb_media_object ||--o{ tb_media_blob : "media_id"
  tb_media_object ||--o{ tb_recording : "media_id"
  tb_product ||--o{ tb_call : "prod_cd"
```

## 배치 수신

```mermaid
erDiagram
  tb_center {
    varchar_20 center_id PK
    varchar_100 center_nm
    varchar_10 center_kind
    varchar_10 rec_layout
    smallint phase
    boolean use_yn
    timestamptz created_at
  }
  tb_call {
    varchar_40 call_id PK
    varchar_60 src_call_id
    varchar_10 data_src
    varchar_20 agent_id FK
    varchar_20 prod_cd FK
    varchar_10 call_type
    varchar_30 policy_no
    timestamptz call_start_at
    numeric_8_2 dur_sec
    smallint cust_age
    boolean elder_yn
    varchar_10 rec_layout
    varchar_20 status
    numeric_5_1 score
    varchar_100 risk_nm
    jsonb mock_meta
    timestamptz created_at
    timestamptz updated_at
  }
  tb_ingest_job {
    varchar_40 job_id PK
    varchar_40 call_id FK
    varchar_10 channel
    smallint priority
    varchar_12 status
    varchar_20 stage
    smallint retry_cnt
    timestamptz next_run_at
    varchar_500 err_msg
    timestamptz received_at
    timestamptz done_at
    int elapsed_ms
  }
  tb_ingest_job_log {
    bigserial log_id PK
    varchar_40 job_id FK
    varchar_20 stage
    varchar_5 level
    varchar_500 msg
    timestamptz at
  }
  tb_batch_schedule {
    varchar_20 schedule_id PK
    boolean active_yn
    time night_start
    time night_end
    time goal_time
    smallint micro_every_min
    time day_from
    time day_to
    smallint par_day
    smallint par_night
    boolean prio_sub
    boolean prio_elder
    smallint retry_max
    smallint retry_gap_min
    varchar_10 holiday_mode
    timestamptz updated_at
    varchar_50 updated_by
  }
  tb_batch_schedule_hist {
    bigserial hist_id PK
    varchar_20 schedule_id FK
    text diff
    varchar_300 reason
    varchar_50 changed_by
    timestamptz changed_at
  }
  tb_transfer {
    date xfer_dt PK
    varchar_20 center_id PK
    int sent_cnt
    int recv_cnt
    int missing_cnt
    varchar_10 status
  }
  tb_batch_schedule ||--o{ tb_batch_schedule_hist : "schedule_id"
  tb_call ||--o{ tb_ingest_job : "call_id"
  tb_center ||--o{ tb_transfer : "center_id"
  tb_ingest_job ||--o{ tb_ingest_job_log : "job_id"
```

## AI 평가/QA

```mermaid
erDiagram
  tb_rubric {
    varchar_30 rubric_id PK
    varchar_200 rubric_nm
    varchar_10 call_type
    varchar_20 version
    varchar_10 status
    date valid_from
    timestamptz created_at
  }
  tb_call {
    varchar_40 call_id PK
    varchar_60 src_call_id
    varchar_10 data_src
    varchar_20 agent_id FK
    varchar_20 prod_cd FK
    varchar_10 call_type
    varchar_30 policy_no
    timestamptz call_start_at
    numeric_8_2 dur_sec
    smallint cust_age
    boolean elder_yn
    varchar_10 rec_layout
    varchar_20 status
    numeric_5_1 score
    varchar_100 risk_nm
    jsonb mock_meta
    timestamptz created_at
    timestamptz updated_at
  }
  tb_ai_eval {
    varchar_40 call_id PK
    varchar_30 rubric_id FK
    varchar_20 engine
    varchar_60 model
    numeric_5_1 ai_total
    smallint conf
    text summary
    varchar_20 outcome
    text reason
    numeric_4_2 speech_rate
    varchar_10 fut_kind
    varchar_5 fut_level
    text fut_why
    jsonb pii
    jsonb raw
    timestamptz evaluated_at
  }
  tb_ai_eval_check {
    varchar_40 call_id PK
    varchar_20 item_id PK
    varchar_10 check_id PK
    varchar_2 verdict
    numeric_5_1 got_pts
    int evidence
    text note
    smallint item_conf
  }
  tb_qa_adjust {
    bigserial adjust_id PK
    varchar_40 call_id FK
    varchar_20 item_id
    varchar_10 check_id
    varchar_2 from_verdict
    varchar_2 to_verdict
    varchar_500 reason
    varchar_20 src
    varchar_30 appeal_id
    varchar_50 adjusted_by
    timestamptz adjusted_at
    boolean current_yn
  }
  tb_qa_review {
    varchar_40 call_id PK
    varchar_10 result
    text memo
    varchar_50 reviewed_by
    timestamptz reviewed_at
  }
  tb_cust_profile {
    varchar_40 call_id PK
    text persona
    text interest
    text pain
    text objection
    int drop_seq
    jsonb answers
    jsonb crm_input
    jsonb mismatch
  }
  tb_call_reason {
    varchar_40 call_id PK
    text summary
    jsonb reasons
    jsonb emotion
    timestamptz analyzed_at
  }
  tb_qa_calib {
    bigserial calib_id PK
    varchar_30 rubric_id FK
    varchar_20 item_id
    numeric_5_1 accept_rate
    text memo
    varchar_10 status
    varchar_50 created_by
    timestamptz created_at
  }
  tb_ai_eval ||--o{ tb_ai_eval_check : "call_id"
  tb_call ||--o{ tb_ai_eval : "call_id"
  tb_call ||--o{ tb_call_reason : "call_id"
  tb_call ||--o{ tb_cust_profile : "call_id"
  tb_call ||--o{ tb_qa_adjust : "call_id"
  tb_call ||--o{ tb_qa_review : "call_id"
  tb_rubric ||--o{ tb_ai_eval : "rubric_id"
  tb_rubric ||--o{ tb_qa_calib : "rubric_id"
```

## 이의/재평가

```mermaid
erDiagram
  tb_agent {
    varchar_20 agent_id PK
    varchar_30 team_id FK
    int agent_no
    varchar_50 display_nm
    varchar_50 real_nm_masked
    smallint career_yrs
    varchar_10 status
    varchar_10 data_src
    timestamptz created_at
    timestamptz updated_at
  }
  tb_call {
    varchar_40 call_id PK
    varchar_60 src_call_id
    varchar_10 data_src
    varchar_20 agent_id FK
    varchar_20 prod_cd FK
    varchar_10 call_type
    varchar_30 policy_no
    timestamptz call_start_at
    numeric_8_2 dur_sec
    smallint cust_age
    boolean elder_yn
    varchar_10 rec_layout
    varchar_20 status
    numeric_5_1 score
    varchar_100 risk_nm
    jsonb mock_meta
    timestamptz created_at
    timestamptz updated_at
  }
  tb_appeal {
    varchar_30 appeal_id PK
    varchar_40 call_id FK
    varchar_20 agent_id FK
    varchar_20 item_id
    varchar_10 check_id
    varchar_2 ai_verdict
    varchar_2 want_verdict
    text reason
    int evidence
    varchar_20 stage
    timestamptz due_at
    varchar_2 lead_verdict
    text lead_memo
    varchar_50 lead_by
    timestamptz lead_at
    text lv2_reason
    text qa_memo
    varchar_50 qa_by
    boolean final_yn
    timestamptz created_at
  }
  tb_appeal_hist {
    bigserial hist_id PK
    varchar_30 appeal_id FK
    varchar_30 action
    text memo
    varchar_50 acted_by
    timestamptz acted_at
  }
  tb_eval_ack {
    varchar_40 call_id PK
    varchar_20 agent_id FK
    varchar_10 ack_type
    timestamptz acked_at
  }
  tb_self_eval {
    varchar_40 call_id PK
    varchar_20 agent_id PK
    jsonb verdicts
    text memo
    timestamptz created_at
  }
  tb_agent ||--o{ tb_appeal : "agent_id"
  tb_agent ||--o{ tb_eval_ack : "agent_id"
  tb_agent ||--o{ tb_self_eval : "agent_id"
  tb_appeal ||--o{ tb_appeal_hist : "appeal_id"
  tb_call ||--o{ tb_appeal : "call_id"
  tb_call ||--o{ tb_eval_ack : "call_id"
  tb_call ||--o{ tb_self_eval : "call_id"
```

## 코칭

```mermaid
erDiagram
  tb_agent {
    varchar_20 agent_id PK
    varchar_30 team_id FK
    int agent_no
    varchar_50 display_nm
    varchar_50 real_nm_masked
    smallint career_yrs
    varchar_10 status
    varchar_10 data_src
    timestamptz created_at
    timestamptz updated_at
  }
  tb_call {
    varchar_40 call_id PK
    varchar_60 src_call_id
    varchar_10 data_src
    varchar_20 agent_id FK
    varchar_20 prod_cd FK
    varchar_10 call_type
    varchar_30 policy_no
    timestamptz call_start_at
    numeric_8_2 dur_sec
    smallint cust_age
    boolean elder_yn
    varchar_10 rec_layout
    varchar_20 status
    numeric_5_1 score
    varchar_100 risk_nm
    jsonb mock_meta
    timestamptz created_at
    timestamptz updated_at
  }
  tb_daily_coaching {
    varchar_20 agent_id PK
    date coach_dt PK
    jsonb basis
    jsonb content
    timestamptz ack_at
    timestamptz created_at
  }
  tb_coaching {
    bigserial coaching_id PK
    varchar_20 agent_id FK
    varchar_40 call_id FK
    varchar_20 kind
    text content
    varchar_10 status
    varchar_50 created_by
    timestamptz created_at
  }
  tb_coach_qa {
    bigserial qa_id PK
    varchar_50 user_id
    text question
    jsonb answer
    timestamptz created_at
  }
  tb_kdb_case {
    varchar_60 case_id PK
    varchar_10 kind
    varchar_30 src
    varchar_40 call_id FK
    int utt_seq
    varchar_200 title
    text why
    text tip
    varchar_10 status
    varchar_50 decided_by
    text decide_memo
    timestamptz created_at
  }
  tb_tutor_session {
    varchar_40 session_id PK
    varchar_20 agent_id FK
    jsonb scenario
    varchar_10 mode
    jsonb tts_persona
    jsonb turns
    numeric_5_1 score
    timestamptz created_at
  }
  tb_agent ||--o{ tb_coaching : "agent_id"
  tb_agent ||--o{ tb_daily_coaching : "agent_id"
  tb_agent ||--o{ tb_tutor_session : "agent_id"
  tb_call ||--o{ tb_coaching : "call_id"
  tb_call ||--o{ tb_kdb_case : "call_id"
```

## 분석

```mermaid
erDiagram
  tb_agent {
    varchar_20 agent_id PK
    varchar_30 team_id FK
    int agent_no
    varchar_50 display_nm
    varchar_50 real_nm_masked
    smallint career_yrs
    varchar_10 status
    varchar_10 data_src
    timestamptz created_at
    timestamptz updated_at
  }
  tb_agent_stat {
    varchar_20 agent_id PK
    char_7 stat_month PK
    numeric_5_2 conv_rate
    numeric_5_2 qa_base
    int qa_base_n
    numeric_5_2 wd_rate
    numeric_5_2 keep_rate
    numeric_5_2 later_rate
    numeric_5_2 eff_score
    varchar_10 data_src
  }
  tb_analysis_run {
    bigserial run_id PK
    varchar_20 kind
    jsonb scope
    jsonb result
    varchar_20 engine
    varchar_50 run_by
    timestamptz created_at
  }
  tb_agent ||--o{ tb_agent_stat : "agent_id"
```

## 실시간

```mermaid
erDiagram
  tb_call {
    varchar_40 call_id PK
    varchar_60 src_call_id
    varchar_10 data_src
    varchar_20 agent_id FK
    varchar_20 prod_cd FK
    varchar_10 call_type
    varchar_30 policy_no
    timestamptz call_start_at
    numeric_8_2 dur_sec
    smallint cust_age
    boolean elder_yn
    varchar_10 rec_layout
    varchar_20 status
    numeric_5_1 score
    varchar_100 risk_nm
    jsonb mock_meta
    timestamptz created_at
    timestamptz updated_at
  }
  tb_live_alert {
    varchar_40 alert_id PK
    varchar_40 call_id FK
    varchar_20 kind
    text msg
    int utt_seq
    varchar_10 status
    timestamptz created_at
  }
  tb_call ||--o{ tb_live_alert : "call_id"
```

## 보장분석

```mermaid
erDiagram
  tb_customer {
    varchar_20 cust_id PK
    varchar_100 cust_label
    smallint age
    char_1 sex
  }
  tb_cov_consent {
    bigserial consent_id PK
    varchar_20 cust_id FK
    varchar_100 scope
    timestamptz agreed_at
    timestamptz expire_at
  }
  tb_cov_snapshot {
    bigserial snap_id PK
    varchar_20 cust_id FK
    jsonb contracts
    jsonb gaps
    jsonb ai_result
    timestamptz created_at
  }
  tb_cov_link {
    varchar_40 link_id PK
    varchar_20 cust_id FK
    timestamptz expire_at
    jsonb views
    timestamptz created_at
  }
  tb_customer ||--o{ tb_cov_consent : "cust_id"
  tb_customer ||--o{ tb_cov_link : "cust_id"
  tb_customer ||--o{ tb_cov_snapshot : "cust_id"
```

## 공통

```mermaid
erDiagram
  tb_api_call_log {
    bigserial log_id PK
    varchar_20 target
    varchar_200 endpoint
    varchar_40 call_id
    int status_code
    int elapsed_ms
    jsonb req_summary
    varchar_500 err_msg
    timestamptz created_at
  }
  tb_llm_compare {
    varchar_40 run_id PK
    varchar_60 engine_a
    varchar_60 engine_b
    boolean split_a
    boolean split_b
    text call_ids
    varchar_10 status
    jsonb summary
    jsonb detail
    varchar_50 created_by
    timestamptz created_at
    timestamptz done_at
  }
  tb_audit_log {
    bigserial audit_id PK
    timestamptz at
    varchar_50 user_id
    varchar_20 role_cd
    varchar_100 action
    varchar_300 target
    varchar_45 ip
  }
```
