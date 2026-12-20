package com.powervoice.vois.cov;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 보장분석 외부 연동 (마이데이터 보험 표준 API + AIG 내부 API). 필드명은 구축 시 금융보안원 규격서로 확정.
 * 지금은 MockMydataGateway(가상 응답)만 있고, 구축 시 같은 인터페이스로 실제 HTTP 구현을 추가한다.
 */
public interface MydataGateway {
    String name();
    JsonNode token(String custId);                       // POST /oauth/2.0/token
    JsonNode insurances(String custId);                  // GET  /v1/insurance/insurances
    JsonNode basic(String custId, String insuNum);       // POST /v1/insurance/insurances/basic
    JsonNode contracts(String custId, String insuNum);   // POST /v1/insurance/insurances/contracts
    JsonNode aigCoverages(String prodCd);                // GET  /aig/v1/products/{id}/coverages
    JsonNode quote(String custId, String prodCd);        // POST /aig/v1/quotes (청약시스템)
}
