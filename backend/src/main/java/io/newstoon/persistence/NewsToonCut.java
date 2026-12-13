package io.newstoon.persistence;

public record NewsToonCut(
        int cutOrder,
        String imageUrl,
        String altText,
        String bubbleType,
        String speakerName,
        String captionText,
        String note
) { }
