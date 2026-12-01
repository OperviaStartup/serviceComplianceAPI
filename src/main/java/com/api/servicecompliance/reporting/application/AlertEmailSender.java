package com.api.servicecompliance.reporting.application;

import com.api.servicecompliance.authentication.domain.model.User;
import com.api.servicecompliance.reporting.domain.model.Alert;

public interface AlertEmailSender {
    String send(Alert alert, User recipient);
}
