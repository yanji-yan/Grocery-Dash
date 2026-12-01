import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Queue;

/**
 * One cashier lane. The queue lives in this class.
 * FIFO (First In, First Out): the first customer to join is the first one served.
 */
public class Lane {
    public static final int MAX_CAPACITY = 8;

    private final int number;
    private final String cashierName;
    private final BufferedImage cashierPicture;

    // EXPLAIN 1 of 9: THE QUEUE - one Queue (LinkedList) per lane
    private final Queue<Customer> queue = new LinkedList<>();

    private int servedCount;
    private Customer currentlyServed;

    public Lane(int number, String cashierName, BufferedImage cashierPicture) {
        this.number = number;
        this.cashierName = cashierName;
        this.cashierPicture = cashierPicture;
    }

    public boolean addCustomer(Customer c) {
        // A full lane (8 customers) refuses new customers
        if (isFull()) {
            return false;
        }
        c.laneNumber = number;
        // EXPLAIN 2 of 9: ENQUEUE - offer() adds at the BACK
        boolean added = queue.offer(c);
        refreshPositions();
        return added;
    }

    public Customer serve() {
        // EXPLAIN 3 of 9: DEQUEUE - poll() removes the FRONT (null if empty)
        Customer c = queue.poll();
        if (c == null) {
            return null;
        }
        c.setPosition(0);
        currentlyServed = c;
        servedCount++;
        refreshPositions();
        return c;
    }

    private void refreshPositions() {
        // EXPLAIN 4 of 9: POSITIONS - front = 1, 2, 3 ... (runs after every offer/poll)
        int pos = 1;
        for (Customer c : queue) {
            c.setPosition(pos++);
        }
    }

    public void clearCurrentlyServed() {
        currentlyServed = null;
    }

    public void reset() {
        queue.clear();
        servedCount = 0;
        currentlyServed = null;
    }

    // EXPLAIN 5 of 9: CHECKING THE QUEUE - isEmpty(), size(), isFull()
    public boolean isEmpty() { return queue.isEmpty(); }

    public boolean isFull() { return queue.size() >= MAX_CAPACITY; }

    public int getWaitingCount() { return queue.size(); }

    public int getServedCount() { return servedCount; }

    public Customer getCurrentlyServed() { return currentlyServed; }

    public List<Customer> getCustomers() { return new ArrayList<>(queue); }

    public int getNumber() { return number; }

    public String getCashierName() { return cashierName; }

    public BufferedImage getCashierPicture() { return cashierPicture; }
}
