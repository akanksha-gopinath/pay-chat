package com.chat.presence;

import com.chat.model.PresenceStatus;
import com.chat.model.UserId;

public interface PresenceObserver {
    void onPresenceChange(UserId userId, PresenceStatus newStatus);
}
