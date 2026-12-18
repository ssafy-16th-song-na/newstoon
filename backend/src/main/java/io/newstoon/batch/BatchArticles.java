package io.newstoon.batch;

import io.newstoon.ai.GenerationPolicy.Mode;
import io.newstoon.batch.NewsToonCreateJob.Provider;
import io.newstoon.collection.ArticleDecision;
import io.newstoon.collection.ArticleEligibility;
import io.newstoon.collection.globalvoices.GlobalVoicesFeedClient;
import io.newstoon.collection.policy.PolicyBriefingClient;
import io.newstoon.persistence.Article;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

@Component
class BatchArticles {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final PolicyBriefingClient policy;
    private final GlobalVoicesFeedClient global;
    private final ArticleEligibility eligibility;

    BatchArticles(PolicyBriefingClient policy, GlobalVoicesFeedClient global, ArticleEligibility eligibility) {
        this.policy = policy;
        this.global = global;
        this.eligibility = eligibility;
    }

    List<Article> fetch(Provider provider, LocalDate date, Mode mode) throws IOException {
        if (mode == Mode.MOCK) {
            String sample = provider == Provider.POLICY_BRIEFING ? "policy-briefing.json" : "global-voices.json";
            try (var input = new ClassPathResource("batch/" + sample).getInputStream()) {
                return List.of(JSON.readValue(input, Article.class));
            }
        }
        return switch (provider) {
            case POLICY_BRIEFING -> policy.fetch(date);
            case GLOBAL_VOICES -> global.fetch();
        };
    }

    ArticleDecision evaluate(Provider provider, Article article, Mode mode) throws IOException {
        if (!provider.name().equals(article.sourceProvider())) {
            return new ArticleDecision.Skipped(ArticleDecision.SkipReason.INVALID_SOURCE);
        }
        if (mode == Mode.GMS) {
            return eligibility.evaluate(article);
        }
        String rights = provider == Provider.GLOBAL_VOICES
                ? new ClassPathResource("batch/global-voices.html").getContentAsString(StandardCharsets.UTF_8) : null;
        return eligibility.evaluatePrepared(article, rights);
    }
}
