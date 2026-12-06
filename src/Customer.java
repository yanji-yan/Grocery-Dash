import java.awt.image.BufferedImage;

/** A customer in a cashier lane: ID, name, picture, queue position. */
public class Customer {
    private final int id;
    private final String name;
    private final BufferedImage picture;
    // Set by Lane.refreshPositions() (see POSITIONS in Lane.java). 1 = front of the lane.
    private int position;

    double x, y;
    double targetX, targetY;
    double v;        // current walking speed (px/s)
    double vx, vy;   // current glide speed while the line shuffles forward
    int laneNumber;
    boolean leaving;
    boolean arriving;  // true while walking in from the door along the bottom walkway
    int leavePhase;

    public Customer(int id, String name, BufferedImage picture) {
        this.id = id;
        this.name = name;
        this.picture = picture;
    }

    public int getId() { return id; }

    public String getIdLabel() { return "C" + id; }

    public String getName() { return name; }

    public BufferedImage getPicture() { return picture; }

    public int getPosition() { return position; }

    public void setPosition(int position) { this.position = position; }

    @Override
    public String toString() {
        return getIdLabel() + " " + name;
    }
}
