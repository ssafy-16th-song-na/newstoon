package io.newstoon.image;

import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/** 개발·CI용 고정 장면. 컷 번호마다 카드 위치를 달리해 순서와 여백을 확인한다. */
final class MockPanel {
    private MockPanel() { }

    static byte[] render(int cut) {
        var image = new BufferedImage(PanelCodec.WIDTH, PanelCodec.HEIGHT, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(0xFAF3E6));
            g.fillRect(0, 0, image.getWidth(), image.getHeight());
            g.setColor(new Color(0xCEE3DA));
            g.fillOval(130, 610, 820, 820);
            g.rotate(Math.toRadians(5 * cut - 12), 540, 1040);
            g.setColor(new Color(0x243A48));
            g.fillRoundRect(266, 736, 580, 640, 36, 36);
            g.setColor(Color.WHITE);
            g.fillRoundRect(250, 720, 580, 640, 36, 36);
            g.setColor(new Color(0xE67E57));
            g.fillRoundRect(310, 780, 460, 280, 20, 20);
            g.setColor(new Color(0x243A48));
            for (int i = 0; i < cut; i++) {
                g.fillRoundRect(310, 1120 + i * 46, 460 - i * 40, 18, 10, 10);
            }
        } finally {
            g.dispose();
        }
        return PanelCodec.encode(image, cut);
    }
}
