package com.curtaincall.seatevent.infra;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import org.jspecify.annotations.Nullable;
import org.postgresql.PGConnection;
import org.postgresql.PGNotification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import com.curtaincall.seatevent.application.SeatEventLoop;
import com.curtaincall.seatevent.domain.SeatChange;

/**
 * 좌석 변경 알림을 받는다: 백엔드마다 DB 연결 하나를 따로 열어 {@code LISTEN seat_changes}로 두고(연결 풀의 연결을 오래 빌리지 않는다),
 * 받은 알림을 좌석 알림 스레드({@link SeatEventLoop})에 넘긴다(spec 2.4, 결정 0441·0450).
 *
 * <ul>
 *   <li>한 번에 받은 알림은 한 번에 넘긴다. 커밋된 순서 그대로다.</li>
 *   <li>연결이 끊기면(DB 재시작, 연결이 죽음) 다시 붙는다. 붙을 때마다(처음 포함) 알림을 받는 공연의 모든 좌석을 다시 읽어 보내게 한다.
 *       끊긴 동안의 NOTIFY는 받지 못하기 때문이다.</li>
 *   <li>조용히 죽은 연결은 알림 기다림이 알아차리지 못하므로, 알림 없이 일정 횟수 기다릴 때마다 연결이 살아 있는지 확인한다.</li>
 * </ul>
 *
 * <p>접속 정보는 애플리케이션의 데이터 소스와 같은 것(JdbcConnectionDetails)을 쓴다. 연결 이름(application_name)은 {@value #APPLICATION_NAME}이다.
 */
@Component
public class SeatChangeListener implements SmartLifecycle {

    /** pg_stat_activity에서 이 연결을 알아보는 이름. */
    public static final String APPLICATION_NAME = "curtain-call-seat-events";

    private static final Logger log = LoggerFactory.getLogger(SeatChangeListener.class);
    /** 알림을 한 번 기다리는 시간. 멈출 때 이 안에 끝난다. */
    private static final int POLL_MILLIS = 500;
    /** 알림 없이 이만큼 기다릴 때마다(약 15초) 연결이 살아 있는지 확인한다. */
    private static final int POLLS_PER_HEALTH_CHECK = 30;
    private static final int HEALTH_CHECK_TIMEOUT_SECONDS = 5;
    private static final Duration MIN_RETRY = Duration.ofSeconds(1);
    private static final Duration MAX_RETRY = Duration.ofSeconds(15);

    private final JdbcConnectionDetails connectionDetails;
    private final SeatEventLoop loop;
    private volatile boolean running;
    private volatile @Nullable Thread thread;

    public SeatChangeListener(JdbcConnectionDetails connectionDetails, SeatEventLoop loop) {
        this.connectionDetails = connectionDetails;
        this.loop = loop;
    }

    /** 스프링이 컨텍스트를 시작할 때 한 번 부른다(start·stop은 한 스레드에서 차례로 불린다). */
    @Override
    public void start() {
        if (running) {
            return;
        }
        running = true;
        Thread listener = new Thread(this::listen, "seat-changes-listener");
        listener.setDaemon(true);
        listener.start();
        thread = listener;
    }

    @Override
    public void stop() {
        running = false;
        Thread listener = thread;
        thread = null;
        if (listener != null) {
            listener.interrupt();
            try {
                listener.join(Duration.ofSeconds(2));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    private void listen() {
        Duration retry = MIN_RETRY;
        while (running) {
            try (Connection connection = open()) {
                try (Statement statement = connection.createStatement()) {
                    statement.execute("LISTEN " + SeatChange.CHANNEL);
                }
                log.info("좌석 변경 알림(LISTEN {})을 받기 시작했다", SeatChange.CHANNEL);
                retry = MIN_RETRY;
                loop.resyncAll();
                receive(connection);
            } catch (SQLException | RuntimeException ex) {
                if (!running) {
                    return;
                }
                log.warn("좌석 변경 알림(LISTEN) 연결이 끊겼다. {} 뒤 다시 붙는다", retry, ex);
                if (!sleep(retry)) {
                    return;
                }
                retry = retry.multipliedBy(2).compareTo(MAX_RETRY) > 0 ? MAX_RETRY : retry.multipliedBy(2);
            }
        }
    }

    private void receive(Connection connection) throws SQLException {
        PGConnection pgConnection = connection.unwrap(PGConnection.class);
        int quietPolls = 0;
        while (running) {
            PGNotification[] notifications = pgConnection.getNotifications(POLL_MILLIS);
            if (notifications != null && notifications.length > 0) {
                deliver(notifications);
                quietPolls = 0;
            } else if (++quietPolls >= POLLS_PER_HEALTH_CHECK) {
                quietPolls = 0;
                if (!connection.isValid(HEALTH_CHECK_TIMEOUT_SECONDS)) {
                    throw new SQLException("좌석 변경 알림 연결이 응답하지 않는다");
                }
            }
        }
    }

    private void deliver(PGNotification[] notifications) {
        List<SeatChange> changes = new ArrayList<>(notifications.length);
        for (PGNotification notification : notifications) {
            if (SeatChange.CHANNEL.equals(notification.getName())) {
                SeatChangePayload.parse(notification.getParameter()).ifPresent(changes::add);
            }
        }
        if (!changes.isEmpty()) {
            loop.seatsChanged(changes);
        }
    }

    private Connection open() throws SQLException {
        Properties properties = new Properties();
        String username = connectionDetails.getUsername();
        String password = connectionDetails.getPassword();
        if (username != null) {
            properties.setProperty("user", username);
        }
        if (password != null) {
            properties.setProperty("password", password);
        }
        properties.setProperty("ApplicationName", APPLICATION_NAME);
        properties.setProperty("tcpKeepAlive", "true");
        return DriverManager.getConnection(connectionDetails.getJdbcUrl(), properties);
    }

    private boolean sleep(Duration duration) {
        try {
            Thread.sleep(duration);
            return true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
