package com.api.servicecompliance.serviceplanning.infrastructure;

import com.api.servicecompliance.authentication.domain.repository.SiteScopeRepository;
import com.api.servicecompliance.serviceplanning.application.SiteAuthorizationPort;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class IdentitySiteAuthorizationAdapter implements SiteAuthorizationPort {
    private final SiteScopeRepository sites;

    public IdentitySiteAuthorizationAdapter(SiteScopeRepository sites) {
        this.sites = sites;
    }

    @Override
    public boolean belongsToCompany(Long siteId, Long companyId) {
        return sites.existsByIdAndCompanyId(siteId, companyId);
    }

    @Override
    public List<SiteOption> listForCompany(Long companyId) {
        return sites.findByCompanyIdOrderByNameAscIdAsc(companyId).stream()
                .map(site -> new SiteOption(site.getId(), site.getName()))
                .toList();
    }
}
