package in.smartattendance.caller;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.List;

public class AgentAccessibilityService extends AccessibilityService {
    public static volatile boolean pendingAutoSend = false;
    public static volatile long armedAtMillis = 0;

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (!pendingAutoSend) return;

        // Safety timeout: disarm after 12 seconds
        if (System.currentTimeMillis() - armedAtMillis > 12000) {
            pendingAutoSend = false;
            return;
        }

        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;

        // Look for WhatsApp's Send button by view ID or content description
        List<AccessibilityNodeInfo> sendButtons =
            root.findAccessibilityNodeInfosByViewId("com.whatsapp:id/send");
        if (sendButtons == null || sendButtons.isEmpty()) {
            sendButtons = root.findAccessibilityNodeInfosByViewId("com.whatsapp.w4b:id/send");
        }
        if (sendButtons == null || sendButtons.isEmpty()) {
            sendButtons = root.findAccessibilityNodeInfosByText("Send");
        }

        if (sendButtons != null) {
            for (AccessibilityNodeInfo node : sendButtons) {
                if (node != null && node.isClickable() && node.isEnabled()) {
                    node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    pendingAutoSend = false;
                    return;
                }
            }
        }
    }

    @Override
    public void onInterrupt() {
        pendingAutoSend = false;
    }
}
