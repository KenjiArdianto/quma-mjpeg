package com.quma.mjpeg;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.ComponentScan;

@SpringBootApplication
@ComponentScan("com.quma.mjpeg")
public class MjpegApplication {

	public static void main(String[] args) {
		SpringApplication.run(MjpegApplication.class, args);
	}

}
