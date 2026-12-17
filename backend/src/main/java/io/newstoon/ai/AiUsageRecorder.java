package io.newstoon.ai;

import io.newstoon.ai.GenerationPolicy.Mode;
import io.newstoon.ai.GenerationPolicy.Source;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(propagation = Propagation.REQUIRES_NEW)
class AiUsageRecorder implements AiUsage {
    private final AiUsageMapper mapper;
    private final AiPricing pricing;
    private final GmsRunGuard guard;

    AiUsageRecorder(AiUsageMapper mapper, AiPricing pricing, GmsRunGuard guard) {
        this.mapper = mapper;
        this.pricing = pricing;
        this.guard = guard;
    }

    @Override
    public boolean begin(Attempt attempt, Mode mode, Source source, boolean cacheHit) {
        if (mode != Mode.GMS || source != Source.GMS || cacheHit) {
            return false;
        }
        var call = attempt.call();
        if (call.purpose() == AiSettings.Purpose.STORYBOARD || call.purpose() == AiSettings.Purpose.IMAGE) {
            guard.lockForDispatch();
            if (guard.check(attempt.generation(), attempt.article(), call) != GmsRunGuard.Decision.ALLOWED) {
                return false;
            }
        }
        var price = pricing.rate(call);
        try {
            return mapper.insert(attempt, attempt.operationId(), price) == 1;
        } catch (DuplicateKeyException duplicate) {
            return false;
        }
    }

    @Override
    public void finish(Attempt attempt, Outcome outcome, Reading reading) {
        if (outcome == Outcome.PENDING) {
            throw new IllegalArgumentException("전송 결과가 필요합니다.");
        }
        // 첫 확정 결과만 저장한다. 같은 이벤트를 다시 받아도 당시 단가와 금액을 유지한다.
        var price = mapper.pendingRate(attempt.attemptId());
        // 응답 모델이 다르면 별칭과 실제 과금 모델의 관계를 확인할 때까지 추정하지 않는다.
        boolean differentModel = reading.responseModel() != null
                && !reading.responseModel().equals(attempt.call().requestedModel());
        var amount = price == null || differentModel ? null : price.estimate(attempt.call().purpose(), reading);
        mapper.finish(attempt, attempt.operationId(), outcome, reading, amount,
                amount == null ? "UNKNOWN" : "ESTIMATED");
    }
}
