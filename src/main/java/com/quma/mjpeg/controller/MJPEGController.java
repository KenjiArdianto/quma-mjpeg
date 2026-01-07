/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */

package com.quma.mjpeg.controller;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

@Controller
@RequiredArgsConstructor
public class MJPEGController {

    @Autowired
    private final AtomicReference<byte[]> latestImage;


    @GetMapping(value = "/mjpeg", produces = "multipart/x-mixed-replace;boundary=frame")
    public void streamMjpeg(HttpServletResponse response) throws IOException, InterruptedException {
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("Connection", "close");
        response.setContentType("multipart/x-mixed-replace;boundary=frame");

        ServletOutputStream out = response.getOutputStream();

        while (true) {
            byte[] image = latestImage.get();
            if (image != null) {
                out.write(("--frame\r\nContent-Type: image/jpeg\r\nContent-Length: " + image.length + "\r\n\r\n").getBytes());
                out.write(image);
                out.write("\r\n".getBytes());
                out.flush();
            }
            Thread.sleep(100); // controls FPS
        }
    }
}