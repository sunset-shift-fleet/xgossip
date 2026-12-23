package in.xnnyygn.xgossip;

import in.xnnyygn.xgossip.updates.AbstractUpdate;
import in.xnnyygn.xgossip.updates.MemberJoinedUpdate;
import in.xnnyygn.xgossip.updates.MemberLeavedUpdate;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class NotificationListTest {

    private final MemberEndpoint a = new MemberEndpoint("localhost", 5302);
    private final MemberEndpoint b = new MemberEndpoint("localhost", 5303);

    @Test
    public void testSuspectAndTake() {
        NotificationList list = new NotificationList(5);
        list.suspectMember(a, 10L, b);
        List<MemberNotification> result = list.take(5);
        assertEquals(1, result.size());
        MemberNotification n = result.get(0);
        assertEquals(a, n.getEndpoint());
        assertTrue(n.isSuspected());
        assertEquals(10L, n.getTimestamp());
        assertEquals(b, n.getBy());
    }

    @Test
    public void testTrustUnknownIgnored() {
        NotificationList list = new NotificationList(5);
        list.trustMember(a, 10L, b);
        assertTrue(list.take(5).isEmpty());
    }

    @Test
    public void testSuspectAgainKeepsFirstTimestamp() {
        NotificationList list = new NotificationList(5);
        list.suspectMember(a, 10L, b);
        list.suspectMember(a, 20L, a);
        MemberNotification n = list.take(1).get(0);
        assertEquals(10L, n.getTimestamp());
        assertEquals(b, n.getBy());
    }

    @Test
    public void testTrustThenSuspect() {
        NotificationList list = new NotificationList(10);
        list.suspectMember(a, 10L, b);
        list.trustMember(a, 20L, a);
        MemberNotification n = list.take(1).get(0);
        assertFalse(n.isSuspected());
        assertEquals(20L, n.getTimestamp());
        assertEquals(a, n.getBy());

        list.trustMember(a, 30L, b);
        assertEquals(20L, list.take(1).get(0).getTimestamp());

        list.suspectMember(a, 40L, b);
        n = list.take(1).get(0);
        assertTrue(n.isSuspected());
        assertEquals(40L, n.getTimestamp());
    }

    @Test
    public void testRemovedAfterThreshold() {
        NotificationList list = new NotificationList(2);
        list.suspectMember(a, 10L, b);
        assertEquals(1, list.take(1).size());
        assertEquals(1, list.take(1).size());
        assertEquals(0, list.take(1).size());
    }

    @Test
    public void testTakeLimit() {
        NotificationList list = new NotificationList(5);
        list.suspectMember(a, 10L, b);
        list.suspectMember(b, 10L, a);
        assertEquals(1, list.take(1).size());
        assertEquals(2, list.take(10).size());
    }

    @Test
    public void testUpdateListAddDispatch() {
        UpdateList updates = new UpdateList(3);
        long id1 = updates.add(new MemberJoinedUpdate(100L, a, 1L));
        long id2 = updates.add(new MemberLeavedUpdate(100L, b, 2L));
        // ids are reassigned by the list
        assertEquals(1L, id1);
        assertEquals(2L, id2);
        List<AbstractUpdate> taken = updates.take(5);
        assertEquals(2, taken.size());
        assertEquals(1L, taken.get(0).getId());
        assertTrue(taken.get(1) instanceof MemberLeavedUpdate);
        assertEquals(2L, taken.get(1).getId());
    }

    @Test
    public void testUpdateListAddUnsupported() {
        UpdateList updates = new UpdateList(3);
        try {
            updates.add(new AbstractUpdate(1L) {
            });
            fail();
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage().startsWith("unsupported update "));
        }
    }

    @Test
    public void testUpdateListDecreaseUnknownIgnored() {
        UpdateList updates = new UpdateList(1);
        updates.decreaseUsefulness(42L);
        assertTrue(updates.take(1).isEmpty());
    }

    @Test
    public void testMemberNotificationGetters() {
        MemberNotification n = new MemberNotification(a, false, 5L, b);
        assertEquals(a, n.getEndpoint());
        assertFalse(n.isSuspected());
        assertEquals(5L, n.getTimestamp());
        assertEquals(b, n.getBy());
    }

}
