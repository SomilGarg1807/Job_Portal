package com.somil.jobportal.controller;

import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import com.somil.jobportal.entity.RecruiterProfile;
import com.somil.jobportal.services.UsersService;

/** The shared page header needs the signed-in user; these controllers otherwise only load the profile being edited or viewed. */
@ControllerAdvice(assignableTypes = {JobSeekerProfileController.class, RecruiterProfileController.class})
class CurrentUserAdvice {

    private final UsersService usersService;

    CurrentUserAdvice(UsersService usersService) {
        this.usersService = usersService;
    }

    @ModelAttribute
    void currentUser(Model model) {
        Object profile = usersService.getCurrentUserProfile();
        model.addAttribute("user", profile);
        model.addAttribute("recruiter", profile instanceof RecruiterProfile);
    }
}
