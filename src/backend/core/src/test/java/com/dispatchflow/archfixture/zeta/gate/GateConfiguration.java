package com.dispatchflow.archfixture.zeta.gate;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

/**
 * Rule 15: a configuration with a {@code @Bean} method, which the rule refuses: a configuration
 * only lists its module's use cases, in its {@code @Import}.
 */
@Import({})
class GateConfiguration {

    @Bean
    Object gateMarker() {
        return new Object();
    }
}
