package com.tomato.order_dispatch_live_tracking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;

import com.tomato.order_dispatch_live_tracking.actor.Actor;
import com.tomato.order_dispatch_live_tracking.actor.ActorRepository;
import com.tomato.order_dispatch_live_tracking.actor.ActorRole;
import com.tomato.order_dispatch_live_tracking.eval.EvalActorsRequest;
import com.tomato.order_dispatch_live_tracking.eval.EvalActorsResponse;
import com.tomato.order_dispatch_live_tracking.eval.EvalActorsService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "APP_OPENAPI_ENABLED=true")
@AutoConfigureMockMvc
class OrderDispatchLiveTrackingApplicationTests {

	@Autowired
	private ActorRepository actorRepository;

	@Autowired
	private EvalActorsService evalActorsService;

	@Autowired
	private MockMvc mockMvc;

	@Test
	void contextLoads() {
	}

	@Test
	@Transactional
	void persistsEvaluationActorFields() {
		BigDecimal latitude = new BigDecimal("37.774900");
		BigDecimal longitude = new BigDecimal("-122.419400");
		EvalActorsResponse response = evalActorsService.createActors(
			new EvalActorsRequest(
				1,
				1,
				1,
				new EvalActorsRequest.Near(latitude, longitude),
				2
			)
		);
		Actor loaded = actorRepository.findById(response.riders().get(0).id())
			.orElseThrow();

		assertEquals(ActorRole.RIDER, loaded.getRole());
		assertEquals(2, loaded.getCapacity());
		assertEquals(latitude, loaded.getLatitude());
		assertEquals(longitude, loaded.getLongitude());
		assertTrue(loaded.getCreatedAt() != null);
		assertTrue(loaded.getLastLocationAt() != null);
		Actor restaurant = actorRepository.findById(response.restaurants().get(0).id())
			.orElseThrow();
		Actor customer = actorRepository.findById(response.customers().get(0).id())
			.orElseThrow();
		assertEquals(latitude, restaurant.getLatitude());
		assertEquals(longitude, restaurant.getLongitude());
		assertEquals(latitude, customer.getLatitude());
		assertEquals(longitude, customer.getLongitude());
		assertTrue(actorRepository.existsByIdAndRole(
			response.restaurants().get(0).id(),
			ActorRole.RESTAURANT
		));
		assertTrue(actorRepository.existsByIdAndRole(
			response.customers().get(0).id(),
			ActorRole.CUSTOMER
		));
	}

	@Test
	void servesOpenApiDocumentationWithoutAuthentication() throws Exception {
		mockMvc.perform(get("/v3/api-docs"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.paths['/api/orders'].post").exists())
			.andExpect(jsonPath("$.paths['/api/orders/{id}/track'].get").exists())
			.andExpect(jsonPath("$.components.securitySchemes.bearerAuth").exists());
	}

	@Test
	void exposesSwaggerUiAtDocsPath() throws Exception {
		mockMvc.perform(get("/docs"))
			.andExpect(status().is3xxRedirection());
	}

}
