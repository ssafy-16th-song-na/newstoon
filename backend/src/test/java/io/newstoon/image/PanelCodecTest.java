package io.newstoon.image;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class PanelCodecTest {
    @Test
    void fitsSquareArtworkWithoutCroppingAndReservesMoreSpaceAtTheTop() throws IOException {
        var input = new BufferedImage(512, 512, BufferedImage.TYPE_INT_ARGB);
        var g = input.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(0, 0, 512, 512);
        g.setColor(Color.RED);
        g.fillRect(0, 120, 30, 280);
        g.fillRect(482, 120, 30, 280);
        g.dispose();
        byte[] jpeg = PanelCodec.normalize(bytes(input, "png"), 1);
        PanelCodec.validate(jpeg, 1);
        var output = ImageIO.read(new ByteArrayInputStream(jpeg));
        assertEquals(1080, output.getWidth());
        assertEquals(1920, output.getHeight());
        assertTrue(output.getColorModel().getColorSpace().isCS_sRGB());
        assertFalse(output.getColorModel().hasAlpha());
        assertTrue(new Color(output.getRGB(540, 480)).getRed() > 248);
        assertTrue(new Color(output.getRGB(540, 1640)).getRed() > 248);
        assertTrue(new Color(output.getRGB(30, 1050)).getRed() > 245);
        assertTrue(new Color(output.getRGB(1050, 1050)).getRed() > 245);
        assertTrue(new Color(output.getRGB(540, 1050)).getBlue() > 245);
    }

    @Test
    void retriesLocalEncodingOnlyToMeetByteLimit() {
        var input = new BufferedImage(1080, 1920, BufferedImage.TYPE_INT_RGB);
        var random = new Random(8);
        for (int y = 0; y < input.getHeight(); y++) {
            for (int x = 0; x < input.getWidth(); x++) {
                input.setRGB(x, y, random.nextInt());
            }
        }
        var bytes = PanelCodec.encode(input, 2);
        assertTrue(bytes.length <= 1_572_864);
        PanelCodec.validate(bytes, 2);
    }

    @Test
    void rejectsWrongFormatDimensionsSizeColorAndBrokenJpeg() throws IOException {
        var valid = MockPanel.render(1);
        var rgb = new BufferedImage(1080, 1920, BufferedImage.TYPE_INT_RGB);
        for (byte[] invalid : new byte[][]{null, new byte[0], new byte[1_572_865], bytes(rgb, "png"),
                bytes(new BufferedImage(540, 960, BufferedImage.TYPE_INT_RGB), "jpg"),
                bytes(new BufferedImage(1080, 1920, BufferedImage.TYPE_BYTE_GRAY), "jpg"),
                Arrays.copyOf(valid, valid.length - 2), new byte[]{-1, -40, -1, -39}}) {
            var error = assertThrows(PanelException.class, () -> PanelCodec.validate(invalid, 3));
            assertEquals(3, error.cutNo());
            assertEquals(PanelException.Reason.INVALID_IMAGE, error.reason());
        }
    }

    @Test
    void rejectsTruncatedPngAndInvalidInputDimensionsBeforeRendering() throws IOException {
        var png = bytes(new BufferedImage(240, 320, BufferedImage.TYPE_INT_RGB), "png");
        assertThrows(PanelException.class, () -> PanelCodec.normalize(Arrays.copyOf(png, png.length - 1), 2));
        for (int[] size : new int[][]{{500, 200}, {10, 500}, {2500, 4100}}) {
            byte[] input = bytes(new BufferedImage(size[0], size[1], BufferedImage.TYPE_INT_RGB), "png");
            assertThrows(PanelException.class, () -> PanelCodec.normalize(input, 2));
        }
    }

    private static byte[] bytes(BufferedImage image, String format) throws IOException {
        var bytes = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(image, format, bytes));
        return bytes.toByteArray();
    }
}
