package com.somil.jobportal.controller;

import java.util.Locale;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import com.somil.jobportal.entity.JobSeekerProfile;
import com.somil.jobportal.entity.RecruiterProfile;
import com.somil.jobportal.services.JobPostActivityService;
import com.somil.jobportal.services.UsersService;

/** The AI studio page. It renders only the forms; every tool on it is a call to {@link AiToolsController}. */
@Controller
public class AiStudioController {
    private final UsersService users;
    private final JobPostActivityService jobs;

    public AiStudioController(UsersService users, JobPostActivityService jobs) {
        this.users = users;
        this.jobs = jobs;
    }

    @GetMapping("/ai")
    public String studio(Model model) {
        Object profile = users.getCurrentUserProfile();
        if (profile == null) return "redirect:/login";
        model.addAttribute("user", profile);
        model.addAttribute("recruiter", profile instanceof RecruiterProfile);
        if (profile instanceof RecruiterProfile recruiter)
            model.addAttribute("myJobs", jobs.getRecruiterJobs(recruiter.getUserAccountId()));
        if (profile instanceof JobSeekerProfile seeker)
            model.addAttribute("hasResume", seeker.getResume() != null && seeker.getResume().toLowerCase(Locale.ROOT).endsWith(".pdf"));
        return "ai-studio";
    }
}
