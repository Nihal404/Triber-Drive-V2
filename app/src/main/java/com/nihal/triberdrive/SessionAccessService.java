package com.nihal.triberdrive;
import android.service.notification.NotificationListenerService;
/** Android requires explicit Notification Access consent to discover other apps' media sessions.
 * No notification contents are stored or transmitted. */
public final class SessionAccessService extends NotificationListenerService {}
