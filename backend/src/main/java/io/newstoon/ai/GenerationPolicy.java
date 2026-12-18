package io.newstoon.ai;

import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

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
    private final AiUsage usage;
    private final AiTextClient client = new AiTextClient();

    @Autowired
    public GenerationPolicy(AiSettings settings, AiUsage usage) {
        this(settings, usage, GMS_URL);
    }

    // 테스트에서만 루프백 서버를 공급자 대신 지정한다. 요청이나 환경변수로 허용 주소를 바꾸지 않는다.
    GenerationPolicy(AiSettings settings, AiUsage usage, String allowedUrl) {
        this.settings = settings;
        this.usage = usage;
        this.allowedUrl = allowedUrl;
    }

    public Run start(Mode requested) {
        return start(requested, AiUsage.Generation.create());
    }

    public Run start(Mode requested, AiUsage.Generation generation) {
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
        return new Run(client.prepare(STORYBOARD, text), image, settings, usage, Objects.requireNonNull(generation));
    }

    public static final class Run {
        private final AiTextClient.Request storyboard;
        private final AiSettings.Image image;
        private final AiSettings settings;
        private final AiUsage usage;
        private final AiUsage.Generation generation;
        private record Approved(AiUsage.ArticleRef article, Object storyboard) { }

        private volatile Approved approved;
        private boolean imagesClaimed;

        private Run(AiTextClient.Request storyboard, AiSettings.Image image,
                    AiSettings settings, AiUsage usage, AiUsage.Generation generation) {
            this.storyboard = storyboard;
            this.image = image;
            this.settings = settings;
            this.usage = usage;
            this.generation = generation;
        }

        public static Run mock() {
            return new Run(null, null, null, null, null);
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

        public AiUsage.Generation generation() {
            requireGms();
            return generation;
        }

        public <T> T requestStoryboard(AiUsage.ArticleRef article, List<Message> messages,
                                       Function<String, T> validate) {
            requireGms();
            Objects.requireNonNull(validate);
            var attempt = AiUsage.Attempt.create(generation, article, AiUsage.Call.storyboard(storyboard.model()));
            ChatResponse response;
            try {
                response = storyboard.call(messages, () -> begin(attempt));
            } catch (AiException e) {
                if (e.reason() == REQUEST_FAILED) {
                    finish(attempt, AiUsage.Outcome.REQUEST_FAILED, AiUsage.Reading.unknown());
                }
                throw e;
            }

            var reading = AiUsage.Reading.from(response);
            var outcome = AiUsage.Outcome.INVALID_RESPONSE;
            T document;
            try {
                var result = response == null ? null : response.getResult();
                var output = result == null ? null : result.getOutput();
                document = Objects.requireNonNull(validate.apply(output == null ? null : output.getText()));
                outcome = AiUsage.Outcome.SUCCESS;
            } finally {
                finish(attempt, outcome, reading);
            }
            approved = new Approved(article, document);
            return document;
        }

        // 실행 개시 후 서버 허용이 철회된 경우도 다음 요청부터 차단한다.
        void begin(AiUsage.Attempt attempt) {
            settings.checkGmsAccess();
            if (!usage.begin(attempt, mode(), Source.GMS, false)) {
                throw new AiException(LIMIT_EXCEEDED, "이미 전송했거나 이전 단계 확인이 필요한 요청입니다.");
            }
        }

        void finish(AiUsage.Attempt attempt, AiUsage.Outcome outcome, AiUsage.Reading reading) {
            usage.finish(attempt, outcome, reading);
        }

        // 재검증된 대본을 사용해도 이후 전송은 GmsRunGuard가 같은 기사·요청의 대본 성공을 확인해야 한다.
        public void restoreStoryboard(AiUsage.ArticleRef article, Object document) {
            requireGms();
            if (approved != null || generation.batchExecutionId() == null) {
                throw new AiException(MODE_MISMATCH, "배치 재실행에만 대본을 복원할 수 있습니다.");
            }
            approved = new Approved(article, document);
        }

        // 동일 실행의 검증된 대본에 대해서만 한 번 개방한다.
        public GmsImages claimImages(Object document, String size, String quality) {
            return claimImages(document, size, quality, 0);
        }

        public synchronized GmsImages claimImages(Object document, String size, String quality, int completed) {
            requireGms();
            var result = approved;
            if (result == null || result.storyboard() != document) {
                throw new AiException(MODE_MISMATCH, "이 실행에서 검증한 기사의 대본이 필요합니다.");
            }
            image.checkRequest(1, size, quality);
            if (imagesClaimed) {
                throw new AiException(LIMIT_EXCEEDED, "같은 실행에서 본편 생성을 다시 요청할 수 없습니다.");
            }
            imagesClaimed = true;
            return new GmsImages(this, result.article(), size, quality, completed);
        }

        public void checkImageOptions(String size, String quality) {
            image().checkRequest(1, size, quality);
        }

        AiSettings.Image image() {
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
