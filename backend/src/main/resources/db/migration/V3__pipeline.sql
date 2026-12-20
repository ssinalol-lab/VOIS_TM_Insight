-- 처리 파이프라인 보강: 상품 기준 정보(AI 평가 프롬프트용), 작업 보류 상태, 발화 속도
ALTER TABLE tb_product ADD COLUMN prod_fact text;
COMMENT ON COLUMN tb_product.prod_fact IS 'AI 평가 프롬프트에 넣는 상품 기준 정보 (공시 기준)';
ALTER TABLE tb_utterance ADD COLUMN syl_rate numeric(4,2);
COMMENT ON COLUMN tb_utterance.syl_rate IS '발화 속도 (음절/초, 12음절 이상 발화만)';
COMMENT ON COLUMN tb_ingest_job.status IS 'RECEIVED / PROCESSING / DONE / RETRY / HOLD(엔진 미설정 대기) / FAILED(DLQ)';
UPDATE tb_product SET prod_fact = '올케어 암보험: 갱신형. 일반암(소액암 제외) 진단비는 가입 후 90일 면책(90일 안 진단 시 미지급). 뇌졸중/급성심근경색증(2대 질병) 진단비는 가입 1년 이내 진단 시 50% 감액 지급.' WHERE prod_cd = 'cancer';
UPDATE tb_product SET prod_fact = '꼭 필요한 상해보험: 10년 갱신형. 통합상해진단비 7개 부위. 상해 상품이라 면책/감액기간 없음(해당 없음). 직업/직무 변경 시 통지 의무.' WHERE prod_cd = 'pa';
UPDATE tb_product SET prod_fact = '올인원 간편보험Ⅱ: 간편 심사(3개월 이내 의료행위, 1년 이내 입원/수술 이력 질문). 일반암 진단비 90일 면책, 2대 질병 진단비 1년 이내 50% 감액.' WHERE prod_cd = 'silver';
UPDATE tb_product SET prod_fact = '보장 든든 건강보험II: 간편 심사(3개월 이내 입원/수술/추가검사 소견, 2년 이내 입원/수술 질문). 갱신 시 보험료 변동 가능.' WHERE prod_cd = 'dental';
-- 시연 대본 콜 C1~C7은 전사가 이미 있으므로 STT 단계를 건너뛴다 (C8은 통화 중 콜이라 배치 대상 아님)
