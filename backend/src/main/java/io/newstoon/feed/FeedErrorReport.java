package io.newstoon.feed;

import jakarta.servlet.ServletException;
import org.apache.catalina.connector.Request;
import org.apache.catalina.connector.Response;
import org.apache.catalina.valves.ValveBase;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;

@Component
final class FeedErrorReport implements WebServerFactoryCustomizer<TomcatServletWebServerFactory> {
    @Override
    public void customize(TomcatServletWebServerFactory factory) {
        // 잘못 인코딩된 경로는 Tomcat이 MVC 진입 전에 400으로 거절한다. 상세 경로의 오류 본문만 맞춘다.
        byte[] error = JsonMapper.builder().build().writeValueAsBytes(FeedController.INVALID_ID);
        factory.addEngineValves(new ValveBase(true) {
            @Override
            public void invoke(Request request, Response response) throws IOException, ServletException {
                if (response.getStatus() == 400 && "GET".equals(request.getMethod())
                        && request.getRequestURI().matches("/api/toons/[^/%]*%[^/]*")
                        && response.setErrorReported()) {
                    response.setSuspended(false);
                    response.setContentType("application/json");
                    response.setContentLength(error.length);
                    response.getOutputStream().write(error);
                    return;
                }
                getNext().invoke(request, response);
            }
        });
    }
}
