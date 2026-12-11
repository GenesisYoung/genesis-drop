package com.genesis_young.genesis_drop;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

import com.genesis_young.genesis_drop.config.SecurityProperties;
import com.genesis_young.genesis_drop.config.TransferProperties;
import com.genesis_young.genesis_drop.config.WebAuthnProperties;
import com.genesis_young.genesis_drop.user.security.AuthProperties;

@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties({ AuthProperties.class, TransferProperties.class, WebAuthnProperties.class,
		SecurityProperties.class })
public class GenesisDropApplication {

	public static void main(String[] args) {
		SpringApplication.run(GenesisDropApplication.class, args);
	}

}
