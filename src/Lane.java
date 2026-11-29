import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import java.util.Queue;

/**
 * One cashier lane. The queue lives in this class.
 * FIFO (First In, First Out): the first customer to join is the first one served.
 *
 *     FRONT (served first)                      BACK (newest)
 *     poll() removes here                       offer() adds here
 *        [ Ana ]  <-  [ Ben ]  <-  [ Cy ]  <-  [ Dee ]
 *       position 1   position 2   position 3   position 4
 *
 * 3 lanes = 3 separate queues. Search "EXPLAIN" to find the key parts in order.
 */
public class Lane {

    /** Maximum customers a lane can hold (so everyone still fits on screen). */
    public static final int MAX_CAPACITY = 8;

    private final int number;  // 1, 2, 3 ...
    private final String cashierName;
    private final BufferedImage cashierPicture;

    // EXPLAIN 1 of 9: THE QUEUE
    // One Queue per lane. LinkedList is the class that follows the Queue (FIFO) rules.
    private final Queue<Customer> queue = new LinkedList<>();

    private int servedCount;
    private Customer currentlyServed;  // last customer removed with poll()

    public Lane(int number, String cashierName, BufferedImage cashierPicture) {
        this.number = number;
        this.cashierName = cashierName;
        this.cashierPicture = cashierPicture;
    }

    /** Adds a customer to the end of the queue using offer(). */
    public boolean addCustomer(Customer c) {
        // A full lane (8 customers) refuses new customers.
        if (isFull()) {
            return false;
        }
        c.laneNumber = number;
        // EXPLAIN 2 of 9: ENQUEUE - offer() adds the customer at the BACK of the line.
        boolean added = queue.offer(c);
        refreshPositions();
        return added;
    }

    /** Serves the first customer using poll(). An empty lane never throws an error. */
    public Customer serve() {
        // EXPLAIN 3 of 9: DEQUEUE - poll() removes the FRONT customer.
        // On an empty queue it returns null instead of crashing.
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

    /** Renumbers everybody still waiting: front = 1, next = 2, ... */
    private void refreshPositions() {
        // EXPLAIN 4 of 9: POSITIONS
        // A for-each loop goes FRONT to BACK, so we number 1, 2, 3, ...
        // Runs after every offer() and poll().
        int pos = 1;
        for (Customer c : queue) {
            c.setPosition(pos++);
        }
    }

    /** Called when the last customer has left the counter and nobody else is waiting. */
    public void clearCurrentlyServed() {
        currentlyServed = null;
    }

    public void reset() {
        queue.clear();
        servedCount = 0;
        currentlyServed = null;
    }

    // EXPLAIN 5 of 9: CHECKING THE QUEUE
    // isEmpty(), size() and isFull() feed the statistics and the "lane is full" message.
    public boolean isEmpty() { return queue.isEmpty(); }

    public boolean isFull() { return queue.size() >= MAX_CAPACITY; }

    public int getWaitingCount() { return queue.size(); }

    public int getServedCount() { return servedCount; }

    public Customer getCurrentlyServed() { return currentlyServed; }

    /** A copy of the queue contents in FIFO order (front first). */
    public List<Customer> getCustomers() { return new ArrayList<>(queue); }

    public int getNumber() { return number; }

    public String getCashierName() { return cashierName; }

    public BufferedImage getCashierPicture() { return cashierPicture; }
}
