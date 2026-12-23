package in.xnnyygn.xgossip.rpc;

import in.xnnyygn.xgossip.Member;
import in.xnnyygn.xgossip.MemberEndpoint;
import in.xnnyygn.xgossip.MemberNotification;
import in.xnnyygn.xgossip.rpc.messages.*;
import in.xnnyygn.xgossip.updates.AbstractUpdate;
import in.xnnyygn.xgossip.updates.MemberJoinedUpdate;
import in.xnnyygn.xgossip.updates.MemberLeavedUpdate;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.util.*;

import static org.junit.Assert.*;

public class PacketProtocolRoundTripTest {

    private final PacketProtocol protocol = new PacketProtocol();
    private final MemberEndpoint sender = new MemberEndpoint("localhost", 5302);
    private final MemberEndpoint recipient = new MemberEndpoint("localhost", 5303);
    private final MemberEndpoint other = new MemberEndpoint("localhost", 5304);

    @SuppressWarnings("unchecked")
    private <T extends AbstractMessage> T roundTrip(T message) {
        DatagramPacket packet = protocol.toPacket(sender, message, recipient);
        RemoteMessage<? extends AbstractMessage> remote = protocol.fromPacket(packet);
        assertEquals(sender, remote.getSender());
        assertEquals(message.getClass(), remote.get().getClass());
        return (T) remote.get();
    }

    @Test
    public void testMemberJoinRpc() {
        MemberJoinRpc m = roundTrip(new MemberJoinRpc(other, 123L));
        assertEquals(other, m.getEndpoint());
        assertEquals(123L, m.getTimeJoined());
    }

    @Test
    public void testMemberJoinResponse() {
        MemberJoinResponse m = roundTrip(new MemberJoinResponse(Arrays.asList(
                new Member(sender, 1L, 0L), new Member(other, 2L, 3L))));
        List<Member> members = new ArrayList<>(m.getMembers());
        assertEquals(2, members.size());
        assertEquals(sender, members.get(0).getEndpoint());
        assertEquals(1L, members.get(0).getTimeAdded());
        assertEquals(other, members.get(1).getEndpoint());
        assertEquals(2L, members.get(1).getTimeAdded());
        assertEquals(3L, members.get(1).getTimeRemoved());
    }

    @Test
    public void testMemberLeavedRpc() {
        MemberLeavedRpc m = roundTrip(new MemberLeavedRpc(other, 77L));
        assertEquals(other, m.getEndpoint());
        assertEquals(77L, m.getTimeLeaved());
    }

    @Test
    public void testMemberUpdatesRpc() {
        List<AbstractUpdate> updates = Arrays.asList(
                new MemberJoinedUpdate(1L, other, 10L),
                new MemberLeavedUpdate(2L, sender, 20L));
        List<MemberNotification> notifications = Collections.singletonList(
                new MemberNotification(other, true, 30L, sender));
        MemberUpdatesRpc m = roundTrip(new MemberUpdatesRpc(55L, updates, notifications, new byte[]{1, 2, 3}));
        assertEquals(55L, m.getExchangeAt());
        assertArrayEquals(new byte[]{1, 2, 3}, m.getMembersDigest());
        assertEquals(2, m.getUpdates().size());
        // joined updates are placed before leaved ones
        MemberJoinedUpdate joined = (MemberJoinedUpdate) m.getUpdates().get(0);
        assertEquals(1L, joined.getId());
        assertEquals(other, joined.getEndpoint());
        assertEquals(10L, joined.getTimeJoined());
        MemberLeavedUpdate leaved = (MemberLeavedUpdate) m.getUpdates().get(1);
        assertEquals(2L, leaved.getId());
        assertEquals(sender, leaved.getEndpoint());
        assertEquals(20L, leaved.getTimeLeaved());
        assertEquals(1, m.getNotifications().size());
        MemberNotification n = m.getNotifications().get(0);
        assertEquals(other, n.getEndpoint());
        assertTrue(n.isSuspected());
        assertEquals(30L, n.getTimestamp());
        assertEquals(sender, n.getBy());
    }

    @Test
    public void testMemberUpdatesRpcLeavedBeforeJoinedIsReordered() {
        List<AbstractUpdate> updates = Arrays.asList(
                new MemberLeavedUpdate(2L, sender, 20L),
                new MemberJoinedUpdate(1L, other, 10L));
        MemberUpdatesRpc m = roundTrip(new MemberUpdatesRpc(1L, updates, Collections.<MemberNotification>emptyList(), new byte[0]));
        assertTrue(m.getUpdates().get(0) instanceof MemberJoinedUpdate);
        assertTrue(m.getUpdates().get(1) instanceof MemberLeavedUpdate);
    }

    @Test
    public void testMemberUpdatesAgreedResponse() {
        Map<Long, Boolean> map = new HashMap<>();
        map.put(1L, true);
        map.put(2L, false);
        MemberUpdatesAgreedResponse m = roundTrip(new MemberUpdatesAgreedResponse(9L, map));
        assertEquals(9L, m.getExchangeAt());
        assertEquals(map, new HashMap<>(m.getUpdatedMap()));
    }

    @Test
    public void testMemberUpdatesResponse() {
        Map<Long, Boolean> map = Collections.singletonMap(4L, true);
        MemberUpdatesResponse m = roundTrip(new MemberUpdatesResponse(8L, map,
                Collections.<AbstractUpdate>singletonList(new MemberJoinedUpdate(4L, other, 5L)),
                new byte[]{9}, 3));
        assertEquals(8L, m.getExchangeAt());
        assertEquals(map, new HashMap<>(m.getUpdatedMap()));
        assertEquals(1, m.getUpdates().size());
        assertEquals(4L, m.getUpdates().get(0).getId());
        assertArrayEquals(new byte[]{9}, m.getMembersDigest());
        assertEquals(3, m.getHopCount());
    }

    @Test
    public void testMembersMergeResponse() {
        Map<Long, Boolean> map = Collections.singletonMap(6L, false);
        MembersMergeResponse m = roundTrip(new MembersMergeResponse(7L, map,
                Collections.singletonList(new Member(other, 1L, 2L)), new byte[]{4, 5}, 2));
        assertEquals(7L, m.getExchangeAt());
        assertEquals(map, new HashMap<>(m.getUpdatedMap()));
        assertEquals(1, m.getMembers().size());
        assertArrayEquals(new byte[]{4, 5}, m.getMembersDigest());
        assertEquals(2, m.getHopCount());
    }

    @Test
    public void testMembersMergedResponse() {
        assertEquals(12L, roundTrip(new MembersMergedResponse(12L)).getExchangeAt());
    }

    @Test
    public void testPingMessages() {
        assertEquals(1L, roundTrip(new PingRpc(1L)).getPingAt());
        assertEquals(2L, roundTrip(new PingResponse(2L)).getPingAt());

        PingRequestRpc req = roundTrip(new PingRequestRpc(3L, other));
        assertEquals(3L, req.getPingAt());
        assertEquals(other, req.getEndpoint());

        ProxyPingRpc proxy = roundTrip(new ProxyPingRpc(4L, other));
        assertEquals(4L, proxy.getPingAt());
        assertEquals(other, proxy.getSourceEndpoint());

        ProxyPingResponse proxyResponse = roundTrip(new ProxyPingResponse(5L, other));
        assertEquals(5L, proxyResponse.getPingAt());
        assertEquals(other, proxyResponse.getSourceEndpoint());

        ProxyPingDoneResponse done = roundTrip(new ProxyPingDoneResponse(6L, other));
        assertEquals(6L, done.getPingAt());
        assertEquals(other, done.getEndpoint());
    }

    @Test
    public void testUnsupportedMessage() {
        try {
            protocol.toPacket(sender, new AbstractMessage() {
            }, recipient);
            fail();
        } catch (ProtocolException e) {
            assertTrue(e.getMessage().startsWith("unsupported message "));
        }
    }

    private DatagramPacket rawPacket(int messageType, boolean withType) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        byte[] host = "h".getBytes();
        out.writeInt(host.length);
        out.write(host);
        out.writeInt(1);
        if (withType) {
            out.writeInt(messageType);
        }
        byte[] b = bytes.toByteArray();
        return new DatagramPacket(b, b.length);
    }

    @Test
    public void testUnknownMessageType() throws IOException {
        try {
            protocol.fromPacket(rawPacket(99, true));
            fail();
        } catch (ParserException e) {
            assertEquals("unexpected message type 99", e.getMessage());
        }
    }

    @Test
    public void testTruncatedPacket() throws IOException {
        try {
            protocol.fromPacket(rawPacket(0, false));
            fail();
        } catch (ParserException e) {
            assertEquals("eof", e.getMessage());
        }
    }

}
