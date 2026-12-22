import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** For the screenshot run: a JPEG copy no larger than 720 pixels beside each PNG given. */
public class Shrink {
    public static void main(String[] args) throws Exception {
        for (String name : args) {
            BufferedImage in = ImageIO.read(new File(name));
            double k = Math.min(1, 720.0 / Math.max(in.getWidth(), in.getHeight()));
            int w = (int) Math.round(in.getWidth() * k), h = (int) Math.round(in.getHeight() * k);
            BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = out.createGraphics();
            g.drawImage(in.getScaledInstance(w, h, Image.SCALE_SMOOTH), 0, 0, null);
            g.dispose();
            ImageIO.write(out, "jpg", new File(name.replaceAll("png$", "jpg")));
        }
    }
}
