package com.somil.jobportal.controller;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.somil.jobportal.ai.roadmap.LearningRoadmapService;
import com.somil.jobportal.ai.search.AiJobSearchService;
import com.somil.jobportal.ai.talent.CandidateSuggestionService;
import com.somil.jobportal.entity.JobPostActivity;
import com.somil.jobportal.entity.JobSeekerProfile;
import com.somil.jobportal.entity.RecruiterProfile;
import com.somil.jobportal.repository.JobSeekerApplyRepository;
import com.somil.jobportal.services.AiAssistantService.AssistantException;
import com.somil.jobportal.services.CandidateAccessService;
import com.somil.jobportal.services.JobPostActivityService;
import com.somil.jobportal.services.ResumeTextService;
import com.somil.jobportal.services.UsersService;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** The AI studio's tools. JSON in and out, so the page is one client of many. */
@RestController
@RequestMapping(value = "/api/ai", consumes = "application/json", produces = "application/json")
public class AiToolsController {
    private final UsersService users;
    private final JobPostActivityService jobs;
    private final JobSeekerApplyRepository applications;
    private final CandidateAccessService files;
    private final ResumeTextService resumes;
    private final AiJobSearchService jobSearch;
    private final LearningRoadmapService roadmaps;
    private final CandidateSuggestionService talent;

    public AiToolsController(UsersService users, JobPostActivityService jobs, JobSeekerApplyRepository applications,
                             CandidateAccessService files, ResumeTextService resumes, AiJobSearchService jobSearch,
                             LearningRoadmapService roadmaps, CandidateSuggestionService talent) {
        this.users = users; this.jobs = jobs; this.applications = applications; this.files = files; this.resumes = resumes;
        this.jobSearch = jobSearch; this.roadmaps = roadmaps; this.talent = talent;
    }

    @PostMapping("/job-search")
    public ResponseEntity<AiJobSearchService.Result> jobSearch(@Valid @RequestBody JobSearchRequest request,
                                                               @RequestHeader(value = "X-Requested-With", defaultValue = "") String requestedWith,
                                                               HttpSession session) {
        JobSeekerProfile profile = seeker(requestedWith);
        ready(jobSearch.isConfigured(), session);
        Set<Integer> applied = applications.findByUserId(profile).stream()
                .map(a -> a.getJob().getJobPostId()).collect(Collectors.toSet());
        List<JobPostActivity> open = jobs.getAll().stream().filter(j -> !applied.contains(j.getJobPostId())).toList();
        String resume = Boolean.TRUE.equals(request.includeResume()) ? resumeText(profile) : "";
        return json(jobSearch.search(profile, request.wish(), resume, open));
    }

    @PostMapping("/roadmap")
    public ResponseEntity<LearningRoadmapService.Roadmap> roadmap(@Valid @RequestBody RoadmapRequest request,
                                                                  @RequestHeader(value = "X-Requested-With", defaultValue = "") String requestedWith,
                                                                  HttpSession session) {
        JobSeekerProfile profile = seeker(requestedWith);
        ready(roadmaps.isConfigured(), session);
        return json(roadmaps.build(profile, request.goal(), request.hoursPerWeek(), request.weeks()));
    }

    @PostMapping("/candidates")
    public ResponseEntity<CandidateSuggestionService.Result> candidates(@Valid @RequestBody CandidateRequest request,
                                                                        @RequestHeader(value = "X-Requested-With", defaultValue = "") String requestedWith,
                                                                        HttpSession session) {
        form(requestedWith);
        if (!(users.getCurrentUserProfile() instanceof RecruiterProfile recruiter))
            throw new AssistantException(403, "Sign in as a recruiter to get candidate suggestions.");
        JobPostActivity job = null;
        if (request.jobId() != null) {
            job = jobs.getOne(request.jobId());
            if (job.getPostedById() == null || !Objects.equals(job.getPostedById().getUserId(), recruiter.getUserAccountId()))
                throw new AssistantException(403, "You can only start from one of your own jobs.");
        }
        ready(talent.isConfigured(), session);
        var spec = new CandidateSuggestionService.Spec(request.role(), request.skills(), request.minExperience(), request.maxExperience(),
                request.maxPay(), request.currency(), request.employmentType(), request.workMode(), request.location(),
                request.maxNoticeDays(), request.notes());
        return json(talent.suggest(spec, job, applications.findByJobPostedByIdUserId(recruiter.getUserAccountId())));
    }

    // A custom header forces a CORS preflight, so another site's form cannot spend provider credit.
    private static void form(String requestedWith) {
        if (!"HotDevJobs".equals(requestedWith)) throw new AssistantException(403, "Please use the AI studio.");
    }

    private JobSeekerProfile seeker(String requestedWith) {
        form(requestedWith);
        if (!(users.getCurrentUserProfile() instanceof JobSeekerProfile profile))
            throw new AssistantException(403, "Sign in as a job seeker to use this tool.");
        return profile;
    }

    private static void ready(boolean configured, HttpSession session) {
        if (!configured) throw new AssistantException(503, "The AI assistant is not set up yet. Please try again later.");
        AiRateLimit.check(session);
    }

    private static <T> ResponseEntity<T> json(T body) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(body);
    }

    /** A resume that cannot be read is not worth failing the search over; the result says whether it was used. */
    private String resumeText(JobSeekerProfile profile) {
        String name = profile.getResume();
        if (name == null || !name.toLowerCase(Locale.ROOT).endsWith(".pdf")) return "";
        try {
            return resumes.extract(files.file(profile, name).getData());
        } catch (IOException | RuntimeException ex) {
            return "";
        }
    }

    @ExceptionHandler(AssistantException.class)
    public ResponseEntity<Map<String, String>> error(AssistantException ex) {
        return ResponseEntity.status(ex.getStatus()).header("Cache-Control", "no-store").body(Map.of("message", ex.getMessage()));
    }

    @ExceptionHandler({ MethodArgumentNotValidException.class, HttpMessageNotReadableException.class })
    public ResponseEntity<Map<String, String>> invalid() {
        return ResponseEntity.badRequest().body(Map.of("message", "Check the fields above and tick the consent box."));
    }

    public record JobSearchRequest(@Size(max = 500) String wish, Boolean includeResume, @AssertTrue boolean consent) { }

    public record RoadmapRequest(@Size(max = 200) String goal, @Min(1) @Max(40) int hoursPerWeek,
                                 @Min(2) @Max(52) int weeks, @AssertTrue boolean consent) { }

    public record CandidateRequest(Integer jobId, @Size(max = 120) String role, @Size(max = 300) String skills,
                                   @Min(0) @Max(60) Integer minExperience, @Min(0) @Max(60) Integer maxExperience,
                                   @DecimalMin("0") BigDecimal maxPay, @Size(max = 3) String currency,
                                   @Size(max = 30) String employmentType, @Size(max = 30) String workMode,
                                   @Size(max = 100) String location, @Min(0) @Max(365) Integer maxNoticeDays,
                                   @Size(max = 500) String notes, @AssertTrue boolean consent) { }
}
