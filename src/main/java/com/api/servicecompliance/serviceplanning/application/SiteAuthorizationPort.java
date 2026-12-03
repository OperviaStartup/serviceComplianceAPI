package com.api.servicecompliance.serviceplanning.application;

import java.util.List;

public interface SiteAuthorizationPort {
    boolean belongsToCompany(Long siteId, Long companyId);
    List<SiteOption> listForCompany(Long companyId);

    record SiteOption(Long id, String name) {}
}
