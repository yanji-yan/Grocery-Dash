import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.Random;

public final class Avatars {
    public static final int W = 40;
    public static final int H = 48;

    private static final Color[] SKIN = {
        new Color(255, 224, 189), new Color(241, 194, 125), new Color(224, 172, 105),
        new Color(198, 134, 66), new Color(141, 85, 36)
    };
    private static final Color[] HAIR = {
        new Color(40, 30, 20), new Color(90, 60, 30), new Color(20, 20, 20),
        new Color(160, 110, 50), new Color(190, 60, 40), new Color(120, 120, 120)
    };
    private static final Color[] SHIRT = {
        new Color(66, 133, 244), new Color(52, 168, 83), new Color(251, 188, 5),
        new Color(171, 71, 188), new Color(0, 172, 193), new Color(255, 112, 67),
        new Color(121, 134, 203), new Color(240, 98, 146)
    };

    private Avatars() { }

    // AVATAR / LOOK: 1 = boy (short hair), 2 = girl (long hair + bow),
    // 3 = other (one fixed "unknown" character: plain gray figure).
    public static final int BOY = 1, GIRL = 2, OTHER = 3;

    public static BufferedImage createCustomer(long seed, int avatar) {
        if (avatar == OTHER) {
            return drawUnknown();   // the same mystery character every time
        }
        return draw(seed, false, null, avatar);
    }

    // UNKNOWN (OTHER): neither boy nor girl: one plain gray figure, no hair, no face
    private static BufferedImage drawUnknown() {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        g.setColor(new Color(84, 110, 122));      // body
        g.fillRoundRect(6, 28, 28, 20, 12, 12);
        g.setColor(new Color(120, 144, 156));     // head
        g.fillOval(10, 4, 20, 22);

        g.dispose();
        return img;
    }

    // STAFF: same boy/girl looks as customers, plus a vest and a cap
    public static BufferedImage createStaff(long seed, Color vest, int look) {
        return draw(seed, true, vest, look);
    }

    private static BufferedImage draw(long seed, boolean staff, Color vest, int look) {
        Random r = new Random(seed);
        Color skin = SKIN[r.nextInt(SKIN.length)];
        Color hair = HAIR[r.nextInt(HAIR.length)];
        Color shirt = staff ? vest : SHIRT[r.nextInt(SHIRT.length)];
        int style = r.nextInt(3);
        if (look == BOY) {
            style = 0;      // short hair
        } else if (look == GIRL) {
            style = 1;      // long hair
        }

        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        g.setColor(shirt);
        g.fillRoundRect(6, 28, 28, 20, 12, 12);
        if (staff) {
            g.setColor(Color.WHITE);
            g.fillRect(17, 28, 6, 8);
            g.fillRoundRect(23, 36, 8, 5, 2, 2);
        }

        g.setColor(skin);
        g.fillOval(10, 4, 20, 22);

        g.setColor(hair);
        g.fillArc(9, 1, 22, 18, 0, 180);
        if (style == 1) {
            g.fillRect(9, 9, 4, 15);
            g.fillRect(27, 9, 4, 15);
        } else if (style == 2) {
            g.fillOval(9, 6, 10, 8);
        }

        if (staff) {
            g.setColor(shirt.darker());
            g.fillArc(8, 0, 24, 18, 0, 180);
            g.fillRoundRect(8, 8, 26, 4, 4, 4);
        }

        if (look == GIRL) {   // hair bow (drawn after the staff cap so it sits on top of it)
            g.setColor(new Color(233, 30, 99));
            g.fillOval(13, 0, 7, 6);
            g.fillOval(20, 0, 7, 6);
            g.fillOval(18, 1, 4, 4);
        }

        g.setColor(Color.BLACK);
        g.fillOval(15, 14, 3, 3);
        g.fillOval(23, 14, 3, 3);
        g.setStroke(new BasicStroke(1.5f));
        g.drawArc(15, 15, 10, 7, 200, 140);

        g.dispose();
        return img;
    }
}
