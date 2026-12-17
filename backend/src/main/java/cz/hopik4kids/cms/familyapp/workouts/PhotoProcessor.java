package cz.hopik4kids.cms.familyapp.workouts;

import cz.hopik4kids.cms.kernel.web.ApiException;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * Workout photos (docs/app-v2.md §3.7): decoded and re-encoded as a fresh JPEG, at most {@link #MAX_SIDE} px on
 * the longer side. Only pixels survive, so all metadata (EXIF incl. GPS, XMP, comments) is gone. The EXIF
 * orientation is applied to the pixels first, so portrait phone photos stay upright.
 * <p>Java decodes JPEG and PNG only; HEIC is refused with 400 and the app sends JPEG (decided in v2, see doc).
 */
public final class PhotoProcessor {

    public static final int MAX_SIDE = 2048;
    private static final float QUALITY = 0.85f;

    private PhotoProcessor() {
    }

    public record Processed(byte[] jpeg, int width, int height) {
    }

    public static Processed process(byte[] input) {
        BufferedImage src;
        try {
            src = ImageIO.read(new ByteArrayInputStream(input));
        } catch (IOException | RuntimeException e) {
            src = null;
        }
        if (src == null) {
            throw ApiException.badRequest("UNSUPPORTED_IMAGE", "Fotku se nepodařilo načíst, pošlete ji prosím jako JPEG");
        }
        int orientation = ExifOrientation.read(input);
        boolean swap = orientation >= 5 && orientation <= 8;
        int w = swap ? src.getHeight() : src.getWidth();
        int h = swap ? src.getWidth() : src.getHeight();
        double scale = Math.min(1.0, (double) MAX_SIDE / Math.max(w, h));
        int outW = Math.max(1, (int) Math.round(w * scale));
        int outH = Math.max(1, (int) Math.round(h * scale));

        BufferedImage out = new BufferedImage(outW, outH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setColor(java.awt.Color.WHITE); // transparent PNG areas
            g.fillRect(0, 0, outW, outH);
            AffineTransform t = new AffineTransform();
            t.scale(scale, scale);
            t.concatenate(orientationTransform(orientation, src.getWidth(), src.getHeight()));
            g.drawImage(src, t, null);
        } finally {
            g.dispose();
        }
        return new Processed(writeJpeg(out), outW, outH);
    }

    /** Maps the stored pixels to the upright image (EXIF orientation 1–8). */
    static AffineTransform orientationTransform(int orientation, int w, int h) {
        AffineTransform t = new AffineTransform();
        switch (orientation) {
            case 2 -> { t.translate(w, 0); t.scale(-1, 1); }
            case 3 -> { t.translate(w, h); t.rotate(Math.PI); }
            case 4 -> { t.translate(0, h); t.scale(1, -1); }
            case 5 -> { t.rotate(-Math.PI / 2); t.scale(-1, 1); }
            case 6 -> { t.translate(h, 0); t.rotate(Math.PI / 2); }
            case 7 -> { t.scale(-1, 1); t.translate(-h, 0); t.translate(0, w); t.rotate(3 * Math.PI / 2); }
            case 8 -> { t.translate(0, w); t.rotate(3 * Math.PI / 2); }
            default -> { }
        }
        return t;
    }

    private static byte[] writeJpeg(BufferedImage img) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream ios = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(ios);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(QUALITY);
            writer.write(null, new IIOImage(img, null, null), param);
        } catch (IOException e) {
            throw new IllegalStateException("JPEG encoding failed", e);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    /** Minimal reader of the EXIF Orientation tag (0x0112) from a JPEG's APP1 segment; 1 when absent. */
    static final class ExifOrientation {

        private ExifOrientation() {
        }

        static int read(byte[] b) {
            try {
                if (b.length < 4 || (b[0] & 0xff) != 0xFF || (b[1] & 0xff) != 0xD8) {
                    return 1;
                }
                int i = 2;
                while (i + 4 <= b.length) {
                    if ((b[i] & 0xff) != 0xFF) {
                        return 1;
                    }
                    int marker = b[i + 1] & 0xff;
                    if (marker == 0xDA || marker == 0xD9) {
                        return 1; // image data starts, no EXIF before it
                    }
                    int len = ((b[i + 2] & 0xff) << 8) | (b[i + 3] & 0xff);
                    int start = i + 4;
                    if (marker == 0xE1 && len >= 8 && start + 6 <= b.length
                            && b[start] == 'E' && b[start + 1] == 'x' && b[start + 2] == 'i' && b[start + 3] == 'f') {
                        return fromTiff(b, start + 6, Math.min(b.length, i + 2 + len));
                    }
                    i += 2 + len;
                }
            } catch (RuntimeException e) {
                return 1;
            }
            return 1;
        }

        private static int fromTiff(byte[] b, int tiff, int end) {
            boolean le = b[tiff] == 'I';
            int ifd = tiff + u32(b, tiff + 4, le);
            int entries = u16(b, ifd, le);
            for (int e = 0; e < entries; e++) {
                int entry = ifd + 2 + e * 12;
                if (entry + 12 > end) {
                    return 1;
                }
                if (u16(b, entry, le) == 0x0112) {
                    int v = u16(b, entry + 8, le);
                    return v >= 1 && v <= 8 ? v : 1;
                }
            }
            return 1;
        }

        private static int u16(byte[] b, int i, boolean le) {
            return le ? (b[i] & 0xff) | ((b[i + 1] & 0xff) << 8) : ((b[i] & 0xff) << 8) | (b[i + 1] & 0xff);
        }

        private static int u32(byte[] b, int i, boolean le) {
            return le ? u16(b, i, true) | (u16(b, i + 2, true) << 16) : (u16(b, i, false) << 16) | u16(b, i + 2, false);
        }
    }
}
