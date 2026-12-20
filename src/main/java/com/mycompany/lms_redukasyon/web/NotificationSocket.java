package com.mycompany.lms_redukasyon.web;

import com.mycompany.lms_redukasyon.services.NotificationHub;
import com.mycompany.lms_redukasyon.services.NotificationService;
import com.mycompany.lms_redukasyon.repositories.NotificationRepository;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.websocket.CloseReason;
import javax.websocket.OnClose;
import javax.websocket.OnError;
import javax.websocket.OnMessage;
import javax.websocket.OnOpen;
import javax.websocket.Session;
import javax.websocket.server.ServerEndpoint;

/**
 * The WebSocket end of the notification hub: {@code ws://host/app/ws/notifications?ticket=...}.
 *
 * <p>Server -> client messages (JSON):
 * <pre>
 * {"type":"ready","unread":3}                         right after connecting
 * {"type":"notification","unread":4,"notification":{..}}   a new notification
 * {"type":"unread","unread":2}                        the count changed (read/dismissed elsewhere)
 * {"type":"pong"}                                     answer to ping
 * </pre>
 * Client -> server messages (JSON, max 1 KB), like calling hub methods:
 * <pre>
 * {"action":"ping"}   {"action":"markRead","id":5}   {"action":"markAllRead"}
 * </pre>
 * A connection without a valid one-time ticket is closed immediately.
 */
@ServerEndpoint("/ws/notifications")
public class NotificationSocket {

    private static final Logger LOG = Logger.getLogger(NotificationSocket.class.getName());
    private static final String USER_ID = "lms.userId";
    /** A connection with no traffic for this long is closed; clients send a ping every few minutes. */
    private static final long IDLE_TIMEOUT_MILLIS = 10 * 60 * 1000;
    private static final Pattern ACTION = Pattern.compile("\"action\"\\s*:\\s*\"([A-Za-z]{1,20})\"");
    private static final Pattern ID = Pattern.compile("\"id\"\\s*:\\s*(\\d{1,18})");

    private final NotificationRepository notifications = new NotificationRepository();

    @OnOpen
    public void onOpen(Session session) {
        List<String> given = session.getRequestParameterMap().get("ticket");
        Long userId = given == null || given.isEmpty() ? null : NotificationHub.INSTANCE.consumeTicket(given.get(0));
        if (userId == null) {
            NotificationHub.close(session, CloseReason.CloseCodes.VIOLATED_POLICY, "Unauthorized");
            return;
        }
        session.getUserProperties().put(USER_ID, userId);
        session.setMaxIdleTimeout(IDLE_TIMEOUT_MILLIS);
        NotificationHub.INSTANCE.register(userId, session);
        NotificationHub.INSTANCE.send(session, "{\"type\":\"ready\",\"unread\":" + notifications.countUnread(userId) + "}");
    }

    @OnMessage(maxMessageSize = 1024)
    public void onMessage(String text, Session session) {
        Object attr = session.getUserProperties().get(USER_ID);
        if (!(attr instanceof Long)) {
            return; // never authenticated
        }
        Long userId = (Long) attr;
        try {
            Matcher action = ACTION.matcher(text == null ? "" : text);
            if (!action.find()) {
                return;
            }
            switch (action.group(1)) {
                case "ping":
                    NotificationHub.INSTANCE.send(session, "{\"type\":\"pong\"}");
                    break;
                case "markRead": {
                    Matcher id = ID.matcher(text);
                    if (id.find() && notifications.markRead(Long.valueOf(id.group(1)), userId)) {
                        NotificationService.pushUnread(userId); // every tab of this user updates
                    }
                    break;
                }
                case "markAllRead":
                    notifications.markAllRead(userId);
                    NotificationService.pushUnread(userId);
                    break;
                default:
                    break; // unknown actions are ignored
            }
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Notification socket message failed", e);
        }
    }

    @OnClose
    public void onClose(Session session) {
        forget(session);
    }

    @OnError
    public void onError(Session session, Throwable error) {
        LOG.log(Level.FINE, "Notification socket error", error);
        forget(session);
    }

    private static void forget(Session session) {
        Object attr = session.getUserProperties().get(USER_ID);
        if (attr instanceof Long) {
            NotificationHub.INSTANCE.unregister((Long) attr, session);
        }
    }
}
