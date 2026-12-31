package com.saavan.server.spring.site;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class SitePagesController {

    @GetMapping({"/privacy", "/privacy/"})
    public String privacy() {
        return "forward:/privacy/index.html";
    }

    @GetMapping({"/preview", "/preview/"})
    public String preview() {
        return "forward:/preview/index.html";
    }
}
