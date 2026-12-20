package com.mycompany.lms_redukasyon.services;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.websocket.CloseReason;
import javax.websocket.Session;

/**
 * The real-time "hub" (the SignalR idea, on plain WebSockets): it knows which browser tabs / clients
 * each user has connected and pushes messages to them.
 *
 * <p>Connecting works like SignalR's negotiate step: an authenticated client first asks
 * {@code POST /api/notifications/negotiate} for a one-time ticket (30 seconds), then opens
 * {@code /ws/notifications?ticket=...}. The ticket - not a cookie - is what authenticates the
 * socket, so a malicious page cannot open a socket as a signed-in user, and clients that can only
 * send a JWT (no cookies) work too.
 *
 * <p>State is in memory: one server instance only. Several instances would need a shared backplane
 * (as SignalR does), e.g. Redis pub/sub.
 */
public final class NotificationHub {

    public static final NotificationHub INSTANCE = new NotificationHub();

    public static final long TICKET_TTL_MILLIS = 30_000;
    static final int MAX_CONNECTIONS_PER_USER = 5;
    private static final int MAX_PENDING_TICKETS = 10_000;

    private static final class Ticket {
        final long userId;
        final long expiresAt;

        Ticket(long userId, long expiresAt) {
            this.userId = userId;
            this.expiresAt = expiresAt;
        }
    }

    private final ConcurrentMap<Long, List<Session>> sessions = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, Ticket> tickets = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    private NotificationHub() {
    }

    // ------------------------------------------------------------------ tickets

    /** A one-time connection ticket for this user, or null if too many are pending. */
    public String issueTicket(long userId) {
        long now = System.currentTimeMillis();
        for (java.util.Iterator<Ticket> it = tickets.values().iterator(); it.hasNext();) {
            if (it.next().expiresAt <= now) {
                it.remove();
            }
        }
        if (tickets.size() >= MAX_PENDING_TICKETS) {
            return null;
        }
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        tickets.put(ticket, new Ticket(userId, now + TICKET_TTL_MILLIS));
        return ticket;
    }

    /** Spends a ticket (it works once). Returns the user id, or null if unknown, used or expired. */
    public Long consumeTicket(String ticket) {
        Ticket t = ticket == null ? null : tickets.remove(ticket);
        return t != null && t.expiresAt > System.currentTimeMillis() ? Long.valueOf(t.userId) : null;
    }

    // ------------------------------------------------------------------ connections

    public void register(Long userId, Session session) {
        sessions.compute(userId, (k, list) -> {
            List<Session> l = list == null ? new CopyOnWriteArrayList<Session>() : list;
            l.add(session);
            while (l.size() > MAX_CONNECTIONS_PER_USER) { // too many tabs: drop the oldest
                close(l.remove(0), CloseReason.CloseCodes.VIOLATED_POLICY, "Too many connections");
            }
            return l;
        });
    }

    public void unregister(Long userId, Session session) {
        sessions.computeIfPresent(userId, (k, list) -> {
            list.remove(session);
            return list.isEmpty() ? null : list;
        });
    }

    int connectionCount(Long userId) {
        List<Session> list = sessions.get(userId);
        return list == null ? 0 : list.size();
    }

    /** Sends one text message to every open connection of the user. Returns how many received it. */
    public int sendToUser(Long userId, String json) {
        List<Session> list = sessions.get(userId);
        int delivered = 0;
        if (list != null) {
            for (Session s : list) {
                if (send(s, json)) {
                    delivered++;
                } else {
                    unregister(userId, s);
                }
            }
        }
        return delivered;
    }

    /** Closes all of a user's connections, e.g. after sign-out or a role change. */
    public void disconnectUser(Long userId) {
        List<Session> list = sessions.remove(userId);
        if (list != null) {
            for (Session s : list) {
                close(s, CloseReason.CloseCodes.NORMAL_CLOSURE, "Signed out");
            }
        }
    }

    /** Sends to one connection. Writes to a session must not overlap, hence the lock. False if it failed. */
    public boolean send(Session session, String json) {
        if (session == null || !session.isOpen()) {
            return false;
        }
        try {
            synchronized (session) {
                session.getBasicRemote().sendText(json);
            }
            return true;
        } catch (IOException | RuntimeException e) {
            close(session, CloseReason.CloseCodes.UNEXPECTED_CONDITION, "Send failed");
            return false;
        }
    }

    public static void close(Session session, CloseReason.CloseCode code, String reason) {
        try {
            if (session != null && session.isOpen()) {
                session.close(new CloseReason(code, reason));
            }
        } catch (IOException | RuntimeException ignored) {
            // already closing
        }
    }
}
