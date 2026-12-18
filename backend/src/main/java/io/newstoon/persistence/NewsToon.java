package io.newstoon.persistence;

import io.newstoon.ai.GenerationPolicy.Source;
import org.apache.ibatis.annotations.AutomapConstructor;

public record NewsToon(long articleId, String title, String summary, String category, String adaptation,
                       Source generationSource, String storyboardJson, Long batchExecutionId) {
    @AutomapConstructor
    public NewsToon { }

    public NewsToon(long articleId, String title, String summary, String category, String adaptation,
                    Source generationSource, String storyboardJson) {
        this(articleId, title, summary, category, adaptation, generationSource, storyboardJson, null);
    }

    public NewsToon(long articleId, String title, String summary, String category, String adaptation) {
        this(articleId, title, summary, category, adaptation, null, null, null);
    }
}
