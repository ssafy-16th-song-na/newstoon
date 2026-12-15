package io.newstoon.image;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;

import static io.newstoon.image.PanelException.Reason.INVALID_IMAGE;

/** 생성 원본만 변환한다. 사전 제작 파일은 저장 규격을 직접 통과해야 한다. */
final class PanelCodec {
    static final int WIDTH = 1080;
    static final int HEIGHT = 1920;
    static final int MAX_BYTES = 1_572_864;
    private static final int MAX_SOURCE_BYTES = 12 * 1024 * 1024;

    private static final byte[] PNG_END = {0, 0, 0, 0, 'I', 'E', 'N', 'D', (byte) 0xae, 0x42, 0x60, (byte) 0x82};

    private PanelCodec() { }

    static byte[] normalize(byte[] original, int cut) {
        BufferedImage source = decode(original, cut, false);
        BufferedImage target = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        var g = target.createGraphics();
        try {
            // 강제 확대나 중앙 잘라내기 대신 원본 전체를 담고 남는 공간을 자막 여백으로 쓴다.
            double scale = Math.min((double) WIDTH / source.getWidth(), (double) HEIGHT / source.getHeight());
            int width = (int) Math.round(source.getWidth() * scale);
            int height = (int) Math.round(source.getHeight() * scale);
            int top = (HEIGHT - height) * 25 / 40;
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, WIDTH, HEIGHT);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(source, (WIDTH - width) / 2, top, width, height, null);
        } finally {
            g.dispose();
        }
        return encode(target, cut);
    }

    static byte[] encode(BufferedImage rgb, int cut) {
        var writer = ImageIO.getImageWritersByFormatName("JPEG").next();
        try {
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            for (float quality : new float[]{0.88f, 0.82f, 0.76f, 0.70f}) {
                var bytes = new ByteArrayOutputStream();
                try (var stream = new MemoryCacheImageOutputStream(bytes)) {
                    writer.setOutput(stream);
                    param.setCompressionQuality(quality);
                    writer.write(null, new IIOImage(rgb, null, null), param);
                }
                if (bytes.size() <= MAX_BYTES) {
                    return bytes.toByteArray();
                }
            }
        } catch (IOException e) {
            throw new PanelException(INVALID_IMAGE, cut);
        } finally {
            writer.dispose();
        }
        throw new PanelException(INVALID_IMAGE, cut);
    }

    static void validate(byte[] jpeg, int cut) {
        decode(jpeg, cut, true);
    }

    private static BufferedImage decode(byte[] bytes, int cut, boolean stored) {
        if (bytes == null || bytes.length < 4 || bytes.length > (stored ? MAX_BYTES : MAX_SOURCE_BYTES)) {
            throw new PanelException(INVALID_IMAGE, cut);
        }
        try (var in = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                throw new PanelException(INVALID_IMAGE, cut);
            }
            var reader = readers.next();
            try {
                boolean jpeg = "JPEG".equalsIgnoreCase(reader.getFormatName());
                if (jpeg) {
                    if (bytes[bytes.length - 2] != (byte) 0xff || bytes[bytes.length - 1] != (byte) 0xd9) {
                        throw new PanelException(INVALID_IMAGE, cut);
                    }
                } else if (stored || !"PNG".equalsIgnoreCase(reader.getFormatName())
                        || bytes.length < PNG_END.length
                        || !Arrays.equals(bytes, bytes.length - PNG_END.length, bytes.length, PNG_END, 0, PNG_END.length)) {
                    throw new PanelException(INVALID_IMAGE, cut);
                }
                // 잘린 JPEG도 ImageIO가 복구해 반환할 수 있으므로 읽기 경고를 실패로 처리한다.
                reader.addIIOReadWarningListener((r, warning) -> { throw new PanelException(INVALID_IMAGE, cut); });
                reader.setInput(in);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width < 1 || height < width || height > 4096 || height > 2L * width
                        || (long) width * height > 12_000_000
                        || (stored && (width != WIDTH || height != HEIGHT))) {
                    throw new PanelException(INVALID_IMAGE, cut);
                }
                BufferedImage image = reader.read(0);
                var color = image.getColorModel();
                if (stored && (!color.getColorSpace().isCS_sRGB() || color.hasAlpha() || color.getNumComponents() != 3)) {
                    throw new PanelException(INVALID_IMAGE, cut);
                }
                return image;
            } finally {
                reader.dispose();
            }
        } catch (IOException | IllegalArgumentException | IndexOutOfBoundsException e) {
            throw new PanelException(INVALID_IMAGE, cut);
        }
    }
}
