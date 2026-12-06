import javax.swing.JPanel;
import javax.swing.Timer;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

public class StorePanel extends JPanel {
    public static final int W = 960;
    public static final int H = 770;

    // WALKWAY: a free strip along the bottom, below the waiting lines. It has two rows:
    // new customers walk in along the upper row, staff walk along the lower row.
    private static final int BOX_BOTTOM = 640;   // bottom of every waiting box
    private static final int BAND_TOP = 648;     // top of the walkway
    private static final int WALKWAY_Y = 668;    // row for customers coming in from the door
    private static final int STAFF_ROW_Y = 722;  // row for walking staff
    private static final int DOOR_Y = H + 30;     // customers appear just below the door (off screen)
    private static final int EXIT_ROW_Y = 700;    // row leaving customers use to walk to the door
    private static final int SERVE_Y = 274;
    private static final int FIRST_SLOT_Y = 318;
    private static final int SLOT_SPACING = 42;

    private static final int WAIT_LEFT = 50;
    private static final int WAIT_RIGHT = 130;
    private static final int SIDE_MIN_Y = 150;    // staff can walk up to here along the sides of the store
    private static final int AISLE_MIN_Y = 205;   // ... and up to here in the aisles (the aisle signs are above)
    private static final int WALK_MAX_Y = 640;    // ... and down to the bottom of the aisles
    private static final double EXIT_SPEED = 300.0;   // px/s: how fast a served customer walks out
    private static final double ARRIVE_SPEED = 250.0; // px/s: how fast a new customer walks to the lane
    private static final double WALK_ACCEL = 600.0;      // px/s^2: customers speed up / slow down gently
    private static final double STAFF_ACCEL = 400.0;     // px/s^2: staff speed up / slow down gently
    private static final double QUEUE_MAX_SPEED = 450.0; // px/s: top speed when the line shuffles forward
    private static final int GAP_X = 40;             // people keep at least this far apart (sideways)
    private static final int GAP_Y = 46;             // ... and this far apart (up and down)

    private static final Color[] LANE_COLORS = {
        new Color(66, 133, 244), new Color(255, 152, 0), new Color(156, 39, 176),
        new Color(0, 150, 136), new Color(233, 30, 99)
    };
    private static final Color QUEUE_COLOR = new Color(156, 39, 176);
    private static final Color[] STAFF_COLORS = {
        new Color(198, 40, 40), new Color(21, 101, 192), new Color(46, 125, 50),
        new Color(239, 108, 0), new Color(106, 27, 154), new Color(0, 131, 143)
    };
    private static final Color[] PRODUCT_COLORS = {
        new Color(229, 57, 53), new Color(251, 192, 45), new Color(67, 160, 71), new Color(30, 136, 229),
        new Color(251, 140, 0), new Color(142, 36, 170), new Color(0, 172, 193), new Color(244, 143, 177)
    };
    private static final String[] AISLE_NAMES = {"Snacks", "Drinks", "Fresh", "Frozen", "Bakery"};
    private static final String[] STAFF_JOBS = {"Stocking shelves", "Pushing a cart", "Mopping the floor"};

    private final List<Lane> lanes = new ArrayList<>();
    private final List<Walker> walkers = new ArrayList<>();
    private final List<Customer> leaving = new ArrayList<>();
    private long lastNanos;       // for time-based movement (same speed on any computer)
    private final Random random = new Random();
    private long[] serveAt;  // when each cashier last served (for the "Next, please!" animation)
    // Unique customer IDs: 101, 102, 103 ...
    private int nextId = 101;

    private double scale = 1.0;
    private int viewW = W;

    public StorePanel(String[] cashierNames, int[] cashierLooks, String[] staffNames, int[] staffLooks) {
        setPreferredSize(new Dimension(W, H));

        for (int i = 0; i < cashierNames.length; i++) {
            BufferedImage pic = Avatars.createStaff(cashierNames[i].hashCode(), STAFF_COLORS[i % STAFF_COLORS.length], cashierLooks[i]);
            lanes.add(new Lane(i + 1, cashierNames[i], pic));
        }
        serveAt = new long[cashierNames.length];
        java.util.Arrays.fill(serveAt, -10000L);

        for (int j = 0; j < staffNames.length; j++) {
            int colourIndex = cashierNames.length + j;
            BufferedImage pic = Avatars.createStaff(staffNames[j].hashCode(), STAFF_COLORS[colourIndex % STAFF_COLORS.length], staffLooks[j]);
            walkers.add(new Walker(staffNames[j], pic, j % STAFF_JOBS.length, j));
        }

        Timer timer = new Timer(8, e -> tick());  // TIMER: tick() runs as often as Swing allows; movement uses real elapsed time
        timer.start();
    }

    public Customer addCustomer(String name, int laneIndex, int avatar) {
        Lane lane = lanes.get(laneIndex);
        if (lane.isFull()) {
            return null;
        }
        // ADD CUSTOMER: unique ID, starts at the entrance
        Customer c = new Customer(nextId++, name, Avatars.createCustomer(random.nextLong(), avatar));
        c.x = doorX();  // the door is in the MIDDLE of the bottom edge
        c.y = DOOR_Y;
        c.arriving = true;  // walks along the bottom walkway, then up into the line
        // Lane.addCustomer() calls queue.offer(): joins the BACK of the lane
        lane.addCustomer(c);
        syncTargets();
        return c;
    }

    public Customer serveLane(int laneIndex) {
        Lane lane = lanes.get(laneIndex);
        // SERVE LANE: Lane.serve() calls queue.poll() (null = empty lane)
        Customer c = lane.serve();
        if (c == null) {  // EMPTY LANE: nothing to serve
            return null;
        }
        serveAt[laneIndex] = System.currentTimeMillis();
        if (c.arriving) {  // served before reaching the line: just step into the lane
            c.arriving = false;
            c.x = laneX(laneIndex);
        }
        c.leaving = true;
        c.leavePhase = 0;
        c.targetX = laneX(laneIndex);
        c.targetY = SERVE_Y;
        leaving.add(c);
        syncTargets();
        return c;
    }

    public void reset() {  // RESET: clears every lane, IDs start again at 101
        for (Lane lane : lanes) {
            lane.reset();
        }
        leaving.clear();
        java.util.Arrays.fill(serveAt, -10000L);
        nextId = 101;
        repaint();
    }

    private void syncTargets() {
        for (int i = 0; i < lanes.size(); i++) {
            for (Customer c : lanes.get(i).getCustomers()) {
                c.targetX = laneX(i);
                // THE PICTURE FOLLOWS THE QUEUE: position 1 = slot nearest the cashier
                c.targetY = slotY(c.getPosition());
            }
        }
    }

    public List<Lane> getLanes() { return lanes; }

    public int getTotalWaiting() {
        int n = 0;
        for (Lane l : lanes) n += l.getWaitingCount();
        return n;
    }

    public int getTotalServed() {
        int n = 0;
        for (Lane l : lanes) n += l.getServedCount();
        return n;
    }

    // STORE SIZE: H = 770 units tall, scaled to the window height; the width follows the window
    private void updateView() {
        if (getHeight() <= 0 || getWidth() <= 0) {
            return;
        }
        scale = getHeight() / (double) H;
        int w = Math.max(700, (int) Math.round(getWidth() / scale));
        if (w != viewW) {
            viewW = w;
            syncTargets();
            for (Walker walker : walkers) {
                walker.relocate();
            }
        }
    }

    // DOOR: one door (entrance AND exit) in the middle of the bottom wall, like a real store
    private int doorX() {
        return viewW / 2;
    }

    private int laneX(int laneIndex) {
        // each lane's box reaches WAIT_LEFT to the left and WAIT_RIGHT to the right of laneX, so the
        // lanes are shifted to make the empty space on the LEFT and on the RIGHT of the store equal
        int shift = (WAIT_RIGHT - WAIT_LEFT) / 2;
        return viewW * (2 * laneIndex + 1) / (2 * lanes.size()) - shift;
    }

    private int slotY(int position) {
        return FIRST_SLOT_Y + (position - 1) * SLOT_SPACING;
    }

    private int[] corridor(int i) {
        if (lanes.size() < 2) {
            return new int[]{60, viewW - 60};
        }
        return new int[]{laneX(i) + WAIT_RIGHT + 8, laneX(i + 1) - WAIT_LEFT - 8};
    }

    // CORRIDORS: left side, every aisle between two lanes, right side (the middle of each free strip)
    private double[] corridorsX() {
        int n = lanes.size();
        double left = (laneX(0) - WAIT_LEFT) / 2.0;
        double right = (viewW + laneX(n - 1) + WAIT_RIGHT) / 2.0;
        java.util.List<Double> list = new ArrayList<>();
        list.add(left);
        if (n >= 2) {
            for (double a : walkwaysX()) {
                list.add(a);
            }
        }
        list.add(right);
        double[] xs = new double[list.size()];
        for (int i = 0; i < xs.length; i++) {
            xs[i] = list.get(i);
        }
        return xs;
    }

    // WALKWAYS: the x position of the middle of every aisle (the free strip between two lanes)
    private double[] walkwaysX() {
        int n = lanes.size();
        if (n < 2) {
            return new double[]{viewW - 60};
        }
        double[] xs = new double[n - 1];
        for (int i = 0; i < n - 1; i++) {
            int[] c = corridor(i);
            xs[i] = (c[0] + c[1]) / 2.0;
        }
        return xs;
    }

    // STAFF: they walk the WHOLE store along the free walkways: up and down the aisles between the
    // lanes and across the bottom walkway. They never enter a waiting line, they all walk at the
    // same time, they pick aisles that nobody else is using, and they slow down smoothly
    // (instead of freezing) when someone is in the way.
    private class Walker {
        final String name;
        final BufferedImage pic;
        final int job;
        final int index;
        double x, y;
        int dir = 1;
        long pauseUntil;
        double waited;       // seconds spent blocked
        double v;            // current walking speed (px/s)
        double stride;       // distance walked so far: drives the walking bob
        final double speed;  // top speed (px/s)
        final java.util.ArrayDeque<double[]> path = new java.util.ArrayDeque<>();

        boolean goTop;     // alternate between the top and the bottom so the WHOLE height gets covered
        int tourIdx = 0;   // mopping staff: which corridor they are on in their tour
        int tourDir = 1;

        Walker(String name, BufferedImage pic, int job, int index) {
            this.name = name;
            this.pic = pic;
            this.job = job;
            this.index = index;
            this.speed = 120 + random.nextDouble() * 40;
            double[] cs = corridorsX();
            if (job == 0) {          // stocking shelves: works at the SIDES of the store
                this.x = (index / 3) % 2 == 0 ? cs[0] : cs[cs.length - 1];
                this.y = SIDE_MIN_Y + 60 + (index * 150) % 300;
                this.goTop = index % 2 == 0;
            } else if (job == 1) {   // pushing a cart: along the bottom, UNDER the lanes
                this.x = viewW * 0.3;
                this.y = STAFF_ROW_Y;
            } else {                 // mopping: goes AROUND the whole store
                tourIdx = Math.min(1, cs.length - 1);
                this.x = cs[tourIdx];
                this.y = AISLE_MIN_Y + 150;
                this.goTop = true;
            }
        }

        double minYOf(int corridor, int count) {
            return corridor == 0 || corridor == count - 1 ? SIDE_MIN_Y : AISLE_MIN_Y;
        }

        int nearest(double[] xs) {
            int cur = 0;
            for (int k = 1; k < xs.length; k++) {
                if (Math.abs(xs[k] - x) < Math.abs(xs[cur] - x)) {
                    cur = k;
                }
            }
            return cur;
        }

        boolean between(double v, double a, double b, double margin) {
            return v > Math.min(a, b) - margin && v < Math.max(a, b) + margin;
        }

        // Each job has its own kind of route:
        //  0 stocking shelves: up and down the SIDES of the store (sometimes crossing to the other side)
        //  1 pushing a cart:   left and right along the bottom, under the lanes
        //  2 mopping:          a tour around the whole store: side, aisle, aisle, side ... and back
        void pickRoute() {
            path.clear();
            if (job == 1) {
                for (int tries = 0; tries < 10; tries++) {
                    double cand = 70 + random.nextDouble() * (viewW - 140);
                    if (Math.abs(cand - x) >= 160) {
                        if (y < STAFF_ROW_Y - 1) {
                            path.add(new double[]{x, STAFF_ROW_Y});
                        }
                        path.add(new double[]{cand, STAFF_ROW_Y});
                        return;
                    }
                }
                return;
            }
            double[] cs = corridorsX();
            int cur = nearest(cs);
            int next;
            if (job == 0) {
                int last = cs.length - 1;
                int here = Math.abs(x - cs[0]) <= Math.abs(x - cs[last]) ? 0 : last;
                next = random.nextInt(4) == 0 ? (here == 0 ? last : 0) : here;
            } else {
                tourIdx += tourDir;
                if (tourIdx < 0 || tourIdx >= cs.length) {
                    tourDir = -tourDir;
                    tourIdx += 2 * tourDir;
                }
                tourIdx = Math.max(0, Math.min(cs.length - 1, tourIdx));
                next = tourIdx;
            }
            // choose a spot that nobody is near, with nobody in the way
            double ty = y;
            boolean found = false;
            for (int tries = 0; tries < 15 && !found; tries++) {
                // sweep the WHOLE height: one trip ends near the top, the next near the bottom
                double lo = minYOf(next, cs.length);
                double span = WALK_MAX_Y - lo;
                double cand = goTop ? lo + random.nextDouble() * span * 0.2
                                    : WALK_MAX_Y - random.nextDouble() * span * 0.2;
                boolean ok = true;
                if (next == cur && Math.abs(cand - y) < 60) {
                    ok = false;  // too short a walk
                }
                if (ok) {
                    ty = cand;
                    found = true;
                }
            }
            goTop = !goTop;
            if (!found) {
                return;  // nowhere good right now: wait a moment and try again
            }
            if (y >= STAFF_ROW_Y - 1) {
                path.add(new double[]{cs[next], STAFF_ROW_Y});
            } else if (cur != next || Math.abs(x - cs[next]) >= 2) {
                path.add(new double[]{x, STAFF_ROW_Y});
                path.add(new double[]{cs[next], STAFF_ROW_Y});
            }
            path.add(new double[]{cs[next], ty});
        }

        void relocate() {
            double[] cs = corridorsX();
            if (job == 1) {
                x = Math.max(70, Math.min(viewW - 70, x));
                y = STAFF_ROW_Y;
            } else if (job == 0) {
                int last = cs.length - 1;
                x = Math.abs(x - cs[0]) <= Math.abs(x - cs[last]) ? cs[0] : cs[last];
                if (y < STAFF_ROW_Y - 1) {
                    y = Math.max(SIDE_MIN_Y, Math.min(WALK_MAX_Y, y));
                }
            } else {
                int k = nearest(cs);
                x = cs[k];
                if (y < STAFF_ROW_Y - 1) {
                    y = Math.max(minYOf(k, cs.length), Math.min(WALK_MAX_Y, y));
                }
                tourIdx = Math.min(tourIdx, cs.length - 1);
            }
            path.clear();
            v = 0;
        }

        private void arrive(double[] t, long now) {
            x = t[0];
            y = t[1];
            path.pollFirst();
            if (path.isEmpty()) {
                v = 0;
                pauseUntil = now + 200 + random.nextInt(600);  // stop and work for a moment
            }
        }

        void step(long now, double dt) {
            if (now < pauseUntil) {
                v = 0;
                return;
            }
            if (path.isEmpty()) {
                pickRoute();
                if (path.isEmpty()) {
                    pauseUntil = now + 400;
                    return;
                }
            }
            double[] t = path.peekFirst();
            double dx = t[0] - x;
            double dy = t[1] - y;
            double dist = Math.hypot(dx, dy);
            if (dist < 0.5) {
                arrive(t, now);
                return;
            }
            double ux = dx / dist;
            double uy = dy / dist;
            // look ahead far enough to be able to stop in time
            double look = v * dt + v * v / (2 * STAFF_ACCEL) + 1;
            boolean blocked = mustWait(this, x, y, x + ux * look, y + uy * look);
            // slow down towards corners and the end of the walk
            double minV = path.size() == 1 ? 25 : 70;
            double top = Math.min(speed, Math.max(minV, Math.sqrt(2 * STAFF_ACCEL * dist)));
            double targetV = blocked ? 0 : top;
            double dv = STAFF_ACCEL * dt;
            v += Math.max(-2 * dv, Math.min(dv, targetV - v));  // braking is quicker than speeding up
            double move = Math.min(dist, v * dt);
            x += ux * move;
            y += uy * move;
            stride += move;
            if (Math.abs(ux) > 0.3) {
                dir = ux > 0 ? 1 : -1;
            }
            if (dist - move < 0.5) {
                arrive(t, now);
            }
        }
    }

    private void tick() {
        updateView();
        long nowN = System.nanoTime();
        double dt = lastNanos == 0 ? 0.016 : Math.min(0.05, (nowN - lastNanos) / 1e9);
        lastNanos = nowN;
        long now = System.currentTimeMillis();
        for (Walker w : walkers) {
            w.step(now, dt);
        }
        for (int i = 0; i < lanes.size(); i++) {
            for (Customer c : lanes.get(i).getCustomers()) {
                if (c.arriving) {
                    // ARRIVING: in through the door, along the bottom walkway to the lane, then straight up into the line
                    double tx = laneX(i);
                    if (Math.abs(c.x - tx) >= 1 && c.y > WALKWAY_Y + 1) {
                        moveCustomer(c, c.x, WALKWAY_Y, ARRIVE_SPEED, dt);  // in through the door, up onto the walkway
                    } else if (Math.abs(c.x - tx) >= 1) {
                        moveCustomer(c, tx, c.y, ARRIVE_SPEED, dt);  // along the walkway
                    } else {
                        c.x = tx;
                        if (Math.abs(c.y - c.targetY) < 1) {
                            c.arriving = false;                  // reached the back of the line
                            c.v = 0;
                            c.vx = 0;
                            c.vy = 0;
                        } else {
                            moveCustomer(c, tx, c.targetY, ARRIVE_SPEED, dt);  // up into the line
                        }
                    }
                } else {
                    smoothMove(c, c.targetX, c.targetY, dt);  // the line shuffles forward smoothly
                }
            }
        }
        // THE SERVED CUSTOMER LEAVES: poll() already removed them from the queue
        Iterator<Customer> it = leaving.iterator();
        while (it.hasNext()) {
            Customer c = it.next();
            if (c.leavePhase == 0) {
                smoothMove(c, c.targetX, c.targetY, dt);
            } else {
                moveCustomer(c, c.targetX, c.targetY, EXIT_SPEED, dt);
            }
            if (c.leavePhase == 0 && Math.abs(c.x - c.targetX) < 1 && Math.abs(c.y - c.targetY) < 1) {
                // phase 1: step out of the lane through its SIDE into the aisle next to it
                c.leavePhase = 1;
                c.v = 0;
                c.vx = 0;
                c.vy = 0;
                c.targetX = exitX(c.laneNumber - 1);
            } else if (c.leavePhase == 1 && Math.abs(c.x - c.targetX) < 1) {
                // phase 2: walk down the aisle to the bottom of the store
                c.leavePhase = 2;
                c.targetY = EXIT_ROW_Y;
            } else if (c.leavePhase == 2 && Math.abs(c.y - c.targetY) < 1) {
                // phase 3: walk along the bottom to the door in the middle
                c.leavePhase = 3;
                c.targetX = doorX();
            } else if (c.leavePhase == 3 && Math.abs(c.x - c.targetX) < 1) {
                // phase 4: out through the door
                c.leavePhase = 4;
                c.targetY = H + 70;
            } else if (c.leavePhase == 4 && c.y > H + 40) {
                it.remove();
                Lane lane = lanes.get(c.laneNumber - 1);
                if (lane.isEmpty() && lane.getCurrentlyServed() == c) {
                    lane.clearCurrentlyServed();  // nobody left -> "Now serving: -"
                }
            }
        }
        repaint();
        java.awt.Toolkit.getDefaultToolkit().sync();
    }

    // SMOOTH MOVE (critically damped spring): starts gently, glides, and settles without a jerk.
    // Used for the line shuffling forward and for stepping up to the cashier.
    private final double[] damp = new double[2];

    private void dampAxis(double current, double target, double vel, double dt) {
        final double smooth = 0.16;
        double omega = 2.0 / smooth;
        double x = omega * dt;
        double e = 1.0 / (1.0 + x + 0.48 * x * x + 0.235 * x * x * x);
        double maxChange = QUEUE_MAX_SPEED * smooth;
        double change = Math.max(-maxChange, Math.min(maxChange, current - target));
        double t = current - change;
        double temp = (vel + omega * change) * dt;
        vel = (vel - omega * temp) * e;
        double out = t + (change + temp) * e;
        if ((target - current > 0) == (out > target)) {
            out = target;
            vel = 0;
        }
        damp[0] = out;
        damp[1] = vel;
    }

    private void smoothMove(Customer c, double tx, double ty, double dt) {
        if (dt <= 0) {
            return;
        }
        dampAxis(c.x, tx, c.vx, dt);
        c.x = damp[0];
        c.vx = damp[1];
        dampAxis(c.y, ty, c.vy, dt);
        c.y = damp[0];
        c.vy = damp[1];
        if (Math.abs(tx - c.x) < 0.05 && Math.abs(ty - c.y) < 0.05) {
            c.x = tx;
            c.y = ty;
        }
    }

    // EXIT SIDE: each lane leaves through the aisle beside it, on its OWN side of the aisle,
    // so the customer never crosses the walkway of the staff in the middle.
    private int exitX(int laneIndex) {
        if (lanes.size() < 2) {
            return laneX(0) + WAIT_RIGHT + 20;  // only one lane: step out to the free space beside it
        }
        if (laneIndex < lanes.size() - 1) {
            return corridor(laneIndex)[0] + 18;   // aisle on its right
        }
        return corridor(laneIndex - 1)[1] - 18;   // last lane: aisle on its left
    }

    // Walks towards a target: speeds up gently, slows down for corners, and brakes smoothly
    // (instead of freezing) when someone more important is in the way.
    private void moveCustomer(Customer c, double tx, double ty, double speed, double dt) {
        double dx = tx - c.x;
        double dy = ty - c.y;
        double dist = Math.hypot(dx, dy);
        if (dist < 0.01) {
            c.v = 0;
            return;
        }
        double ux = dx / dist;
        double uy = dy / dist;
        double look = c.v * dt + c.v * c.v / (2 * WALK_ACCEL) + 1;
        boolean blocked = mustWait(c, c.x, c.y, c.x + ux * look, c.y + uy * look);
        double top = Math.min(speed, Math.max(80, Math.sqrt(2 * WALK_ACCEL * dist)));
        double targetV = blocked ? 0 : top;
        double dv = WALK_ACCEL * dt;
        c.v += Math.max(-2 * dv, Math.min(dv, targetV - c.v));
        double move = Math.min(dist, c.v * dt);
        c.x += ux * move;
        c.y += uy * move;
    }

    // KEEP APART: a person waits instead of walking into someone who matters more.
    // Rank: leaving customer > arriving customer > staff. The top one never waits, so nobody gets stuck.
    private boolean mustWait(Object self, double x, double y, double nx, double ny) {
        for (Walker w : walkers) {
            if (tooClose(self, x, y, nx, ny, w, w.x, w.y)) {
                return true;
            }
        }
        for (Customer c : leaving) {
            if (tooClose(self, x, y, nx, ny, c, c.x, c.y)) {
                return true;
            }
        }
        for (Lane lane : lanes) {
            for (Customer c : lane.getCustomers()) {
                if (c.arriving && tooClose(self, x, y, nx, ny, c, c.x, c.y)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean tooClose(Object self, double x, double y, double nx, double ny, Object other, double ox, double oy) {
        if (other == self) {
            return false;
        }
        if (Math.abs(nx - ox) >= GAP_X || Math.abs(ny - oy) >= GAP_Y) {
            return false;  // far enough away
        }
        if (Math.hypot(nx - ox, ny - oy) >= Math.hypot(x - ox, y - oy)) {
            return false;  // walking away from them is always fine
        }
        if (self instanceof Walker && other instanceof Walker) {
            return false;  // staff members just walk through each other
        }
        return rank(other) > rank(self);
    }

    private int rank(Object o) {
        if (o instanceof Customer) {
            Customer c = (Customer) o;
            return (c.leaving ? 3_000_000 : 2_000_000) - c.getId();
        }
        return 1_000_000 - ((Walker) o).index;
    }

    // BACKGROUND CACHE: floor, shelves and sign are drawn once into an image, then copied each frame
    private BufferedImage bgCache;
    private int bgCacheW, bgCacheH, bgCacheViewW;

    private static final java.util.Map<Integer, Font> FONTS = new java.util.HashMap<>();

    private static Font font(int style, int size) {
        return FONTS.computeIfAbsent(style * 1000 + size, k -> new Font("SansSerif", style, size));
    }

    private void setHints(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
    }

    @Override
    protected void paintComponent(Graphics g0) {
        updateView();
        int pw = getWidth();
        int ph = getHeight();
        if (pw <= 0 || ph <= 0) {
            return;
        }
        if (bgCache == null || bgCacheW != pw || bgCacheH != ph || bgCacheViewW != viewW) {
            bgCache = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_RGB);
            Graphics2D bg = bgCache.createGraphics();
            setHints(bg);
            bg.scale(scale, scale);
            paintBackground(bg);
            paintAisles(bg);
            bg.dispose();
            bgCacheW = pw;
            bgCacheH = ph;
            bgCacheViewW = viewW;
        }
        g0.drawImage(bgCache, 0, 0, null);

        Graphics2D g = (Graphics2D) g0.create();
        setHints(g);
        g.scale(scale, scale);

        for (int i = 0; i < lanes.size(); i++) {
            paintLane(g, i);
        }
        paintDoor(g);
        paintWalkers(g);
        for (int i = 0; i < lanes.size(); i++) {
            for (Customer c : lanes.get(i).getCustomers()) {
                paintCustomer(g, c, QUEUE_COLOR, true);
            }
        }
        for (Customer c : leaving) {
            paintCustomer(g, c, QUEUE_COLOR, false);
        }
        g.dispose();
    }

    private void paintBackground(Graphics2D g) {
        for (int y = 0; y < H; y += 40) {
            for (int x = 0; x < viewW + 40; x += 40) {
                boolean alt = ((x / 40) + (y / 40)) % 2 == 0;
                g.setColor(alt ? new Color(238, 241, 243) : new Color(226, 230, 233));
                g.fillRect(x, y, 40, 40);
            }
        }

        g.setPaint(new GradientPaint(0, 0, new Color(250, 244, 232), 0, 100, new Color(232, 222, 204)));
        g.fillRect(0, 0, viewW, 100);

        Random r = new Random(42);
        int[] boardY = {42, 84};
        for (int row = 0; row < boardY.length; row++) {
            int by = boardY[row];
            int x = 4;
            while (x < viewW - 10) {
                int pw = 12 + r.nextInt(12);
                int ph = 16 + r.nextInt(16);
                Color c = PRODUCT_COLORS[r.nextInt(PRODUCT_COLORS.length)];
                g.setColor(c);
                g.fillRoundRect(x, by - ph, pw, ph, 4, 4);
                g.setColor(new Color(255, 255, 255, 90));
                g.fillRect(x + 2, by - ph + 3, Math.max(2, pw / 3), ph - 6);
                g.setColor(new Color(255, 255, 255, 170));
                g.fillRect(x + 1, by - ph + ph / 2 - 3, pw - 2, 6);
                x += pw + 2;
            }
            g.setColor(new Color(141, 110, 99));
            g.fillRect(0, by, viewW, 5);
            g.setColor(new Color(0, 0, 0, 35));
            g.fillRect(0, by + 5, viewW, 3);
        }
        g.setColor(new Color(0, 0, 0, 70));
        g.fillRect(0, 96, viewW, 5);

        int sw = 440;
        int sx = viewW / 2 - sw / 2;
        g.setColor(new Color(0, 0, 0, 60));
        g.fillRoundRect(sx + 4, 24, sw, 52, 18, 18);
        g.setColor(new Color(27, 94, 32));
        g.fillRoundRect(sx, 20, sw, 52, 18, 18);
        g.setColor(new Color(255, 213, 79));
        g.setStroke(new BasicStroke(3f));
        g.drawRoundRect(sx + 4, 24, sw - 8, 44, 14, 14);
        g.setStroke(new BasicStroke(1f));
        g.setColor(Color.WHITE);
        g.setFont(font(Font.BOLD, 34));
        drawFit(g, "GROCERY DASH", viewW / 2, 59, sw - 40, true);
    }

    private void paintDoor(Graphics2D g) {
        int dx = doorX();
        g.setColor(new Color(62, 39, 35));
        g.fillRoundRect(dx - 56, H - 46, 112, 46, 10, 10);       // door frame
        g.setColor(new Color(179, 229, 252));
        g.fillRect(dx - 49, H - 40, 46, 40);                     // glass, left half
        g.fillRect(dx + 3, H - 40, 46, 40);                      // glass, right half
        g.setColor(new Color(255, 255, 255, 120));
        g.drawLine(dx - 40, H - 34, dx - 28, H - 20);            // shine
        g.drawLine(dx + 12, H - 34, dx + 24, H - 20);
        g.setColor(new Color(46, 125, 50));
        g.fillRoundRect(dx - 62, H - 70, 124, 20, 8, 8);         // sign above the door
        g.setColor(Color.WHITE);
        g.setFont(font(Font.BOLD, 12));
        drawFit(g, "ENTRANCE / EXIT", dx, H - 55, 116, true);
    }

    private void paintAisles(Graphics2D g) {
        // WALKWAY: free strip along the bottom (no lines to cross)
        g.setColor(new Color(255, 253, 231, 150));
        g.fillRoundRect(10, BAND_TOP, viewW - 20, H - BAND_TOP - 8, 16, 16);

        if (lanes.size() < 2) {
            return;
        }
        for (int i = 0; i < lanes.size() - 1; i++) {
            int[] c = corridor(i);
            int mid = (c[0] + c[1]) / 2;

            g.setColor(new Color(255, 253, 231, 150));
            g.fillRect(c[0], 108, c[1] - c[0], BOX_BOTTOM - 108);
            g.setColor(new Color(255, 193, 7, 200));
            g.setStroke(new BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[]{10f, 8f}, 0f));
            g.drawLine(c[0], 108, c[0], BOX_BOTTOM);
            g.drawLine(c[1], 108, c[1], BOX_BOTTOM);
            g.setStroke(new BasicStroke(1f));

            g.setColor(new Color(120, 120, 120));
            g.drawLine(mid - 30, 101, mid - 30, 114);
            g.drawLine(mid + 30, 101, mid + 30, 114);
            g.setColor(new Color(21, 101, 192));
            g.fillRoundRect(mid - 46, 114, 92, 34, 8, 8);
            g.setColor(Color.WHITE);
            g.setFont(font(Font.BOLD, 12));
            drawFit(g, "AISLE " + (i + 1), mid, 128, 84, true);
            g.setFont(font(Font.PLAIN, 11));
            drawFit(g, AISLE_NAMES[i % AISLE_NAMES.length], mid, 142, 84, true);

            // sign: served customers walk down this aisle, then along the bottom to the door
            g.setColor(new Color(46, 125, 50));
            g.fillRoundRect(mid - 34, BOX_BOTTOM - 28, 68, 22, 8, 8);
            g.setColor(Color.WHITE);
            g.setFont(font(Font.BOLD, 12));
            drawFit(g, "TO EXIT", mid, BOX_BOTTOM - 12, 60, true);
        }
    }

    private void paintWalkers(Graphics2D g0) {
        long now = System.currentTimeMillis();
        for (Walker w : walkers) {
            Graphics2D g = (Graphics2D) g0.create();
            g.translate(w.x, w.y);  // exact (sub-pixel) position, so the movement is smooth
            // the bob follows the distance walked and only happens while really walking
            double bob = Math.sin(w.stride / 10.0) * 2.0 * Math.min(1.0, w.v / 60.0);
            int top = -29;

            g.setColor(new Color(0, 0, 0, 40));
            g.fillOval(-18, 27, 36, 10);

            Graphics2D b = (Graphics2D) g.create();
            b.translate(0, bob);
            if (w.dir > 0) {
                b.drawImage(w.pic, -24, top, 48, 58, null);
            } else {
                b.drawImage(w.pic, 24, top, -24, top + 58, 0, 0, Avatars.W, Avatars.H, null);
            }
            drawProp(b, w.job, w.dir * 36, top, w.dir, now);
            b.dispose();

            g.setFont(font(Font.BOLD, 11));
            FontMetrics fm = g.getFontMetrics();
            int tw = fm.stringWidth(w.name);
            // slide the tags sideways if needed so they never go off the edge of the screen
            double tagX = Math.max(tw / 2.0 + 7 - w.x, Math.min(viewW - w.x - tw / 2.0 - 7, 0));
            double jobX = Math.max(72 - w.x, Math.min(viewW - w.x - 72, 0));
            g.setColor(new Color(255, 255, 255, 225));
            g.fillRoundRect((int) Math.round(tagX) - tw / 2 - 5, top - 20, tw + 10, 16, 8, 8);
            g.setColor(new Color(30, 30, 30));
            g.drawString(w.name, (float) (tagX - tw / 2.0), top - 8);

            g.setFont(font(Font.PLAIN, 10));
            g.setColor(new Color(70, 70, 70));
            drawFit(g, STAFF_JOBS[w.job], (int) Math.round(jobX), 44, 140, true);
            g.dispose();
        }
    }

    private void drawProp(Graphics2D g, int job, int px, int top, int dir, long now) {
        if (job == 0) {
            g.setColor(new Color(161, 110, 60));
            g.fillRect(px - 11, top + 30, 22, 18);
            g.setColor(new Color(110, 70, 35));
            g.drawRect(px - 11, top + 30, 22, 18);
            g.drawLine(px - 11, top + 39, px + 11, top + 39);
        } else if (job == 1) {
            g.setColor(new Color(200, 200, 205));
            g.fillRect(px - 14, top + 28, 28, 14);
            g.setColor(new Color(90, 90, 100));
            g.drawRect(px - 14, top + 28, 28, 14);
            for (int k = -8; k <= 8; k += 8) {
                g.drawLine(px + k, top + 28, px + k, top + 42);
            }
            g.drawLine(px - dir * 14, top + 28, px - dir * 20, top + 20);
            g.fillOval(px - 10, top + 44, 7, 7);
            g.fillOval(px + 3, top + 44, 7, 7);
        } else {
            double swing = Math.sin(now / 150.0) * 8;
            g.setColor(new Color(121, 85, 72));
            g.setStroke(new BasicStroke(2f));
            g.draw(new java.awt.geom.Line2D.Double(px, top + 18, px + swing, top + 54));
            g.setStroke(new BasicStroke(1f));
            g.setColor(new Color(100, 181, 246));
            g.fill(new java.awt.geom.RoundRectangle2D.Double(px + swing - 10, top + 52, 20, 7, 4, 4));
        }
    }

    private void paintLane(Graphics2D g, int i) {
        Lane lane = lanes.get(i);
        Color color = LANE_COLORS[i % LANE_COLORS.length];
        int cx = laneX(i);
        int areaX = cx - WAIT_LEFT;
        int areaW = WAIT_LEFT + WAIT_RIGHT;
        int mid = areaX + areaW / 2;

        g.setColor(new Color(QUEUE_COLOR.getRed(), QUEUE_COLOR.getGreen(), QUEUE_COLOR.getBlue(), 35));
        g.fillRoundRect(areaX, 252, areaW, BOX_BOTTOM - 252, 16, 16);
        g.setColor(new Color(QUEUE_COLOR.getRed(), QUEUE_COLOR.getGreen(), QUEUE_COLOR.getBlue(), 120));
        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[]{6f, 5f}, 0f));
        g.drawRoundRect(areaX, 252, areaW, BOX_BOTTOM - 252, 16, 16);
        g.setStroke(new BasicStroke(1f));

        g.setColor(color);
        g.fillRoundRect(mid - 38, 112, 76, 20, 10, 10);
        g.setColor(Color.WHITE);
        g.setFont(font(Font.BOLD, 12));
        drawFit(g, "LANE " + lane.getNumber(), mid, 127, 70, true);

        long now = System.currentTimeMillis();
        // NEXT, PLEASE: the cashier hops for a moment after serving
        long elapsed = now - serveAt[i];
        int yoff = (int) Math.round(Math.sin(now / 300.0 + i * 2) * 1.5);
        if (elapsed >= 0 && elapsed < 900) {
            yoff = -(int) Math.abs(10 * Math.sin(elapsed / 900.0 * Math.PI * 2));
            g.setColor(Color.WHITE);
            g.fillRoundRect(mid - 112, 142, 80, 22, 10, 10);
            g.setColor(new Color(60, 60, 60));
            g.drawRoundRect(mid - 112, 142, 80, 22, 10, 10);
            g.setFont(font(Font.BOLD, 11));
            drawFit(g, "Next, please!", mid - 72, 157, 74, true);
        }
        g.drawImage(lane.getCashierPicture(), mid - 20, 138 + yoff, null);
        g.setColor(new Color(30, 30, 30));
        g.setFont(font(Font.BOLD, 12));
        drawFit(g, lane.getCashierName(), mid, 198, 190, true);

        g.setColor(new Color(121, 85, 72));
        g.fillRoundRect(mid - 70, 204, 140, 24, 8, 8);
        g.setColor(new Color(161, 136, 127));
        g.fillRoundRect(mid - 70, 204, 140, 7, 8, 8);
        g.setColor(new Color(55, 71, 79));
        g.fillRoundRect(mid + 36, 208, 28, 16, 4, 4);
        g.setColor(new Color(129, 199, 132));
        g.fillRect(mid + 39, 211, 22, 8);

        Customer served = lane.getCurrentlyServed();
        g.setColor(new Color(40, 40, 40));
        g.setFont(font(Font.BOLD, 12));
        String text = served == null ? "Now serving: -" : "Now serving: " + served.getName() + " (" + served.getIdLabel() + ")";
        drawFit(g, text, mid, 244, 200, true);

        if (lane.isEmpty()) {
            g.setColor(new Color(120, 120, 120));
            g.setFont(font(Font.PLAIN, 11));
            drawFit(g, "(empty lane)", mid, FIRST_SLOT_Y + 4, 110, true);
        }
    }

    private void paintCustomer(Graphics2D gOut, Customer c, Color laneColor, boolean showBadge) {
        Graphics2D g = (Graphics2D) gOut.create();
        g.translate(c.x, c.y);  // exact (sub-pixel) position, so the movement is smooth
        int x = 0;
        int y = 0;

        g.drawImage(c.getPicture(), x - 18, y - 21, 36, 42, null);

        if (showBadge) {
            g.setColor(laneColor);
            g.fillOval(x - 42, y - 10, 20, 20);
            g.setColor(Color.WHITE);
            g.setFont(font(Font.BOLD, 11));
            drawFit(g, String.valueOf(c.getPosition()), x - 32, y + 4, 16, true);
        }

        g.setColor(new Color(30, 30, 30));
        g.setFont(font(Font.BOLD, 12));
        drawFit(g, c.getName(), x + 24, y - 2, 102, false);
        g.setColor(new Color(90, 90, 90));
        g.setFont(font(Font.PLAIN, 11));
        g.drawString("ID: " + c.getIdLabel(), x + 24, y + 12);
        g.dispose();
    }

    private void drawFit(Graphics2D g, String s, int x, int y, int maxWidth, boolean center) {
        Font original = g.getFont();
        FontMetrics fm = g.getFontMetrics(original);
        int w = fm.stringWidth(s);
        if (w > maxWidth) {
            float size = original.getSize2D() * maxWidth / w;
            g.setFont(original.deriveFont(Math.max(8f, size)));
            fm = g.getFontMetrics();
            w = fm.stringWidth(s);
        }
        g.drawString(s, center ? x - w / 2 : x, y);
        g.setFont(original);
    }
}
