package io.newstoon.ai;

import org.springframework.ai.chat.messages.Message;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

import static io.newstoon.ai.AiException.Reason.*;
import static io.newstoon.ai.AiSettings.Purpose.STORYBOARD;

/** 관리자 요청 스레드에서 실행을 열고, 검증된 실행 객체만 배치 단계에 전달한다. */
@Component
public final class GenerationPolicy {
    public enum Mode { MOCK, GMS, LOCAL }
    public enum Source { PREGENERATED, GMS, LOCAL }

    private static final String GMS_URL = "https://gms.ssafy.io/gmsapi/api.openai.com/v1";
    private final AuthenticationTrustResolverImpl trust = new AuthenticationTrustResolverImpl();
    private final AiSettings settings;
    private final String allowedUrl;
    private final AiTextClient client = new AiTextClient();

    @Autowired
    public GenerationPolicy(AiSettings settings) {
        this(settings, GMS_URL);
    }

    // 테스트에서만 루프백 서버를 공급자 대신 지정한다. 요청이나 환경변수로 허용 주소를 바꾸지 않는다.
    GenerationPolicy(AiSettings settings, String allowedUrl) {
        this.settings = settings;
        this.allowedUrl = allowedUrl;
    }

    public Run start(Mode requested) {
        if (requested == null || requested == Mode.MOCK) {
            return Run.mock();
        }
        if (requested != Mode.GMS) {
            throw new AiException(UNSUPPORTED_MODE, "로컬 모델 생성은 아직 지원하지 않습니다.");
        }
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (!trust.isAuthenticated(auth)
                || auth.getAuthorities().stream().noneMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()))) {
            throw new AiException(ADMIN_REQUIRED, "관리자만 GMS 시연 배치를 실행할 수 있습니다.");
        }
        settings.checkGmsAccess();

        // 이미지 단계의 설정 오류도 비용이 드는 첫 대본 요청 전에 발견한다.
        var text = settings.text(STORYBOARD);
        var image = settings.image();
        if (!allowedUrl.equals(text.endpoint().baseUrl()) || !allowedUrl.equals(image.endpoint().baseUrl())) {
            throw new AiException(INVALID_CONFIGURATION, "대본과 이미지에 GMS 기본 주소를 각각 지정하세요.");
        }
        if (image.maxImages() != 1) {
            throw new AiException(INVALID_RUN_LIMIT, "이미지는 요청당 한 장씩 생성해야 합니다.");
        }
        return new Run(client.prepare(STORYBOARD, text), image);
    }

    public static final class Run {
        private final AiTextClient.Request storyboard;
        private final AiSettings.Image image;

        private Run(AiTextClient.Request storyboard, AiSettings.Image image) {
            this.storyboard = storyboard;
            this.image = image;
        }

        public static Run mock() {
            return new Run(null, null);
        }

        public Mode mode() {
            return storyboard == null ? Mode.MOCK : Mode.GMS;
        }

        /** 값이 없는 모의 실행은 공개 대상이 아니다. */
        public Optional<Source> publicationSource() {
            return mode() == Mode.MOCK ? Optional.empty() : Optional.of(Source.GMS);
        }

        public boolean recordsGmsUsage() {
            return mode() == Mode.GMS;
        }

        public String requestStoryboard(List<Message> messages) {
            requireGms();
            return storyboard.call(messages);
        }

        public AiSettings.Image image() {
            requireGms();
            return image;
        }

        private void requireGms() {
            if (mode() != Mode.GMS) {
                throw new AiException(MODE_MISMATCH, "모의 실행에서 외부 모델을 사용할 수 없습니다.");
            }
        }
    }
}
