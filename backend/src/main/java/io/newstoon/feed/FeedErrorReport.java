package io.newstoon.feed;

import jakarta.servlet.ServletException;
import org.apache.catalina.connector.Request;
import org.apache.catalina.connector.Response;
import org.apache.catalina.valves.ValveBase;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.security.config.annotation.web.builders.WebSecurity;
import org.springframework.security.config.annotation.web.configuration.WebSecurityCustomizer;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;

@Component
final class FeedErrorReport implements WebServerFactoryCustomizer<TomcatServletWebServerFactory>, WebSecurityCustomizer {
    private static final byte[] INVALID_ID = JsonMapper.builder().build().writeValueAsBytes(FeedController.INVALID_ID);

    @Override
    public void customize(WebSecurity web) {
        // 세미콜론 등이 포함된 경로는 방화벽에서 그대로 거절하고 기존 피드 오류 형식만 유지한다.
        web.requestRejectedHandler((request, response, failure) -> {
            if ("GET".equals(request.getMethod()) && request.getRequestURI().matches("/api/toons/[^/]+")) {
                response.setStatus(400);
                response.setContentType("application/json");
                response.getOutputStream().write(INVALID_ID);
            } else {
                response.sendError(400);
            }
        });
    }

    @Override
    public void customize(TomcatServletWebServerFactory factory) {
        // 잘못 인코딩된 경로는 Tomcat이 MVC 진입 전에 400으로 거절한다. 상세 경로의 오류 본문만 맞춘다.
        factory.addEngineValves(new ValveBase(true) {
            @Override
            public void invoke(Request request, Response response) throws IOException, ServletException {
                if (response.getStatus() == 400 && "GET".equals(request.getMethod())
                        && request.getRequestURI().matches("/api/toons/[^/%]*%[^/]*")
                        && response.setErrorReported()) {
                    response.setSuspended(false);
                    response.setContentType("application/json");
                    response.setContentLength(INVALID_ID.length);
                    response.getOutputStream().write(INVALID_ID);
                    return;
                }
                getNext().invoke(request, response);
            }
        });
    }
}
