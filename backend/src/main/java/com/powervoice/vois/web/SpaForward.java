package com.powervoice.vois.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** React 빌드(frontend/dist → static)를 Spring Boot에서 함께 서비스할 때, 화면 경로 새로 고침을 index.html로 돌림 */
@Controller
public class SpaForward {
    @GetMapping({"/review", "/calls/{id}", "/my", "/upload", "/batch", "/dashboard", "/scores", "/coaching", "/tutor", "/appeals", "/coverage", "/live", "/llm", "/inbox", "/admin-script"})
    public String index() { return "forward:/index.html"; }
}
