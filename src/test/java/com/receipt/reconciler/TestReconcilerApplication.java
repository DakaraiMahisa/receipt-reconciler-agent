package com.receipt.reconciler;

import org.springframework.boot.SpringApplication;

public class TestReconcilerApplication {

	public static void main(String[] args) {
		SpringApplication.from(ReconcilerApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
