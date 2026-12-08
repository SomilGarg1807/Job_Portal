package com.somil.jobportal.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.somil.jobportal.ai.roadmap.LearningRoadmapService;
import com.somil.jobportal.ai.search.AiJobSearchService;
import com.somil.jobportal.ai.talent.CandidateSuggestionService;
import com.somil.jobportal.entity.JobCompany;
import com.somil.jobportal.entity.JobLocation;
import com.somil.jobportal.entity.JobPostActivity;
import com.somil.jobportal.entity.JobSeekerApply;
import com.somil.jobportal.entity.JobSeekerProfile;
import com.somil.jobportal.entity.Skills;

/** Calls the real model through OpenRouter. Opt in with -Dlive.ai=true and OPENROUTER_API_KEY set; CI never runs it. */
class AiStudioLiveTests {
    String key;
    String model;

    @BeforeEach void enabled() {
        key = System.getenv("OPENROUTER_API_KEY");
        assumeTrue(Boolean.getBoolean("live.ai") && key != null && !key.isBlank(), "live AI test not enabled");
        model = System.getenv().getOrDefault("OPENROUTER_MODEL", OpenRouter.DEFAULT_MODEL);
    }

    @Test void jobSearchPicksSurviveVerification() {
        var result = new AiJobSearchService(key, model).search(person(1, "Aarav", "Java", "Spring Boot", "4"), "Remote backend roles please",
                "Aarav Example, aarav@example.invalid, +91 98765 43210. Built payment APIs with Spring Boot and Kafka at Acme, 2021 - 2025.",
                List.of(job(1, "Senior Java Engineer", "Remote-Only", "Design Spring Boot microservices for our billing platform. Strong Java required."),
                        job(2, "Office Manager", "Office-Only", "Run the front office and manage vendors."),
                        job(3, "Data Analyst", "Partial-Remote", "Build SQL dashboards for the finance team.")));
        System.out.println("LIVE JOB SEARCH " + result);
        assertThat(result.jobs()).isNotEmpty();
        assertThat(result.jobs().get(0).jobId()).isEqualTo(1);
    }

    @Test void roadmapHasPhases() {
        var roadmap = new LearningRoadmapService(key, model).build(person(1, "Aarav", "Java", "Spring Boot", "4"), "Senior backend engineer", 5, 8);
        System.out.println("LIVE ROADMAP " + roadmap);
        assertThat(roadmap.phases()).hasSizeGreaterThanOrEqualTo(2);
        assertThat(roadmap.strengths()).isNotEmpty();
    }

    @Test void candidateSuggestionsSurviveVerification() {
        var role = job(10, "Senior Java Engineer", "Partial-Remote", "<h3>Requirements</h3><ul><li>Java and Spring Boot</li><li>Kafka</li></ul>");
        var spec = new CandidateSuggestionService.Spec(null, "Java, Spring Boot", 2, null, new BigDecimal("30"), "INR", "Full-Time", null, null, null, null);
        var result = new CandidateSuggestionService(key, model).suggest(spec, role, List.of(
                apply(person(1, "Aarav", "Java", "Spring Boot", "4"), role),
                apply(person(2, "Maya", "Python", "Pandas", "3"), role),
                apply(person(3, "Ravi", "Go", "Kubernetes", "5"), role)));
        System.out.println("LIVE CANDIDATES " + result);
        assertThat(result.candidates()).isNotEmpty();
        assertThat(result.candidates().get(0).candidateId()).isEqualTo(1);
    }

    private static JobSeekerProfile person(int id, String name, String skill, String second, String years) {
        var p = new JobSeekerProfile();
        p.setUserAccountId(id); p.setFirstName(name); p.setLastName("Example");
        p.setProfessionalHeadline(skill + " developer"); p.setDesiredJobTitle("Senior " + skill + " developer");
        p.setTotalExperienceYears(new BigDecimal(years)); p.setExpectedCtc(new BigDecimal("20")); p.setCompensationCurrency("INR");
        p.setRemotePreference("Remote-Only"); p.setEmploymentType("Full-Time"); p.setCity("Pune"); p.setCountry("India");
        p.setSkills(new ArrayList<>(List.of(new Skills(null, skill, "Advanced", years, p), new Skills(null, second, "Intermediate", "2", p))));
        return p;
    }

    private static JobPostActivity job(int id, String title, String mode, String description) {
        var j = new JobPostActivity();
        j.setJobPostId(id); j.setJobTitle(title); j.setRemote(mode); j.setJobType("Full-time"); j.setDescriptionOfJob(description);
        j.setJobCompanyId(new JobCompany(null, "Northstar", "")); j.setJobLocationId(new JobLocation(null, "Pune", "Maharashtra", "India"));
        return j;
    }

    private static JobSeekerApply apply(JobSeekerProfile p, JobPostActivity job) {
        return new JobSeekerApply(null, p, job, new Date(), "");
    }
}
