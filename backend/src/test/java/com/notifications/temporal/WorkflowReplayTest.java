package com.notifications.temporal;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.temporal.testing.WorkflowReplayer;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Replays captured histories against the versioned workflow. The fixtures must
 * come from a cluster that ran the pre-change code; see resources/history/README.md.
 */
class WorkflowReplayTest {

    @Test
    void replaysPreChangeWebSocketHistory() throws Exception {
        replay("websocket-v1.json");
    }

    @Test
    void replaysExternalHistory() throws Exception {
        replay("external-v1.json");
    }

    private static void replay(String name) throws Exception {
        Path history = Path.of("src/test/resources/history", name);
        assumeTrue(Files.exists(history),
            "capture " + name + " from a pre-change deployment (see resources/history/README.md)");
        new WorkflowReplayer().replayWorkflowExecution(history.toFile(), NotificationDeliveryWorkflowImpl.class);
    }
}
