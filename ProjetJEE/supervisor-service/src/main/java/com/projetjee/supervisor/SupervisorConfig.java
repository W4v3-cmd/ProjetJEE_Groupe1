package com.projetjee.supervisor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SupervisorConfig {

    @Bean
    public ForkTable forkTable(@Value("${forks.count}") int count,
                               @Value("${supervisor.locking}") boolean locking) {
        return locking ? new LockedForkTable(count) : new ForkTable(count);
    }
}
