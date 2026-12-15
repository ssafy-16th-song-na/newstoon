package io.newstoon.ai;

import io.newstoon.ai.AiSettings.Purpose;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Map;

import static io.newstoon.ai.AiSettings.Purpose.*;

/** docs/gms-compatibility.md의 확인된 단가만 사용한다. */
@Component
public final class AiPricing {
    public enum Unit { TOKEN, IMAGE }

    // TOKEN은 입력과 출력에 각각 과금하고 IMAGE는 장당 단가만 적용한다.
    public record Rate(String priceVersion, String currency, Unit priceUnit, BigDecimal unitPrice, BigDecimal outputPrice) {
        public Rate {
            if (priceVersion == null || priceVersion.isBlank() || currency == null || currency.isBlank()
                    || priceUnit == null || unitPrice == null || unitPrice.signum() < 0
                    || (outputPrice != null && (outputPrice.signum() < 0 || priceUnit == Unit.IMAGE))) {
                throw new IllegalArgumentException("AI 단가 설정을 확인하세요.");
            }
        }

        BigDecimal estimate(Purpose purpose, AiUsage.Reading reading) {
            if (priceUnit == Unit.IMAGE) {
                return purpose == IMAGE && reading.imageCount() != null
                        ? unitPrice.multiply(BigDecimal.valueOf(reading.imageCount())) : null;
            }
            if (reading.inputTokens() == null) {
                return null;
            }
            // totalTokens는 대조용이다. 입력과 출력에 다시 더하지 않는다.
            var input = unitPrice.multiply(BigDecimal.valueOf(reading.inputTokens()));
            if (purpose == EMBEDDING) {
                return input;
            }
            if (reading.outputTokens() == null || outputPrice == null) {
                return null;
            }
            return input.add(outputPrice.multiply(BigDecimal.valueOf(reading.outputTokens())));
        }
    }

    private final Map<Purpose, Map<String, Rate>> rates;

    AiPricing() {
        this(Map.of(
                STORYBOARD, Map.of("gpt-4.1-mini", tokens("0.004", "0.016")),
                IMAGE, Map.of("gpt-image-2", tokens("0.08", "0.3")),
                CHAT, Map.of("gpt-4o-mini", tokens("0.0015", "0.006")),
                EMBEDDING, Map.of("text-embedding-3-small", tokens("0.0002", null))));
    }

    AiPricing(Map<Purpose, Map<String, Rate>> rates) {
        this.rates = Map.copyOf(rates);
    }

    private static Rate tokens(String input, String output) {
        return new Rate("GMS-2026-12-15", "CREDIT", Unit.TOKEN, new BigDecimal(input),
                output == null ? null : new BigDecimal(output));
    }

    Rate rate(AiUsage.Call call) {
        return rates.getOrDefault(call.purpose(), Map.of()).get(call.requestedModel());
    }
}
