package com.zj.infrastructure.config;

import com.zj.domain.repository.demand.IBusinessStatusQueryRepository;
import com.zj.domain.service.demand.BusinessStatusDomainService;
import com.zj.domain.service.demand.StatusTransitionDomainService;
import com.zj.domain.service.service.EnvironmentDomainService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 领域服务装配：领域包保持对框架无感知，由基础设施层统一注册为 Spring Bean。
 */
@Configuration
public class DomainServiceConfiguration {

    @Bean
    public BusinessStatusDomainService businessStatusDomainService(
            IBusinessStatusQueryRepository businessStatusRepository) {
        return new BusinessStatusDomainService(businessStatusRepository);
    }

    @Bean
    public StatusTransitionDomainService statusTransitionDomainService(
            IBusinessStatusQueryRepository businessStatusRepository) {
        return new StatusTransitionDomainService(businessStatusRepository);
    }

    @Bean
    public EnvironmentDomainService environmentDomainService() {
        return new EnvironmentDomainService();
    }
}
