package com.tomato.order_dispatch_live_tracking;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class OrderDispatchLiveTrackingApplication {

	public static void main(String[] args) {
		SpringApplication.run(OrderDispatchLiveTrackingApplication.class, args);
	}

}
