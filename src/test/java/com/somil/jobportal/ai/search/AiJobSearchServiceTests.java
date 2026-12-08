package com.somil.jobportal.ai.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import com.somil.jobportal.ai.search.AiJobSearchService.Draft;
import com.somil.jobportal.ai.search.AiJobSearchService.Match;
import com.somil.jobportal.ai.search.AiJobSearchService.Pick;
import com.somil.jobportal.entity.JobCompany;
import com.somil.jobportal.entity.JobLocation;
import com.somil.jobportal.entity.JobPostActivity;
import com.somil.jobportal.entity.JobSeekerProfile;
import com.somil.jobportal.entity.Skills;
import com.somil.jobportal.services.AiAssistantService.AssistantException;

class AiJobSearchServiceTests {

    @Test void resumeLosesContactDetailsAndNameButKeepsDates() {
        String scrubbed = AiJobSearchService.scrub("""
                Aarav Sharma
                aarav.sharma@example.invalid | +91 98765 43210 | linkedin.com/in/aarav-s | https://github.com/aarav
                Java developer at Acme, 2019 - 2023. Aarav's team shipped Kafka pipelines.""", profile());
        assertThat(scrubbed).doesNotContain("Aarav", "Sharma", "example.invalid", "98765", "linkedin", "github")
                .contains("Java developer at Acme, 2019 - 2023", "Kafka pipelines", "[email]", "[phone]", "[link]", "[name]");
    }

    @Test void shortlistPutsTheRequestFirstThenTheProfileAndIsCapped() {
        var jobs = List.of(job(1, "Office Manager", "Run the front office."), job(2, "Java Engineer", "Build Java APIs."),
                job(3, "Data Analyst", "Build SQL dashboards."));
        assertThat(AiJobSearchService.shortlist(profile(), "data analyst roles", jobs))
                .extracting(JobPostActivity::getJobPostId).containsExactly(3, 2, 1);
        assertThat(AiJobSearchService.shortlist(profile(), "", jobs)).first()
                .extracting(JobPostActivity::getJobPostId).isEqualTo(2);
        var many = new ArrayList<JobPostActivity>();
        for (int i = 0; i < 45; i++) many.add(job(100 + i, "Role " + i, "Work."));
        assertThat(AiJobSearchService.shortlist(profile(), "", many)).hasSize(AiJobSearchService.SHORTLIST);
    }

    @Test void verifyKeepsOnlyListedJobsQuotedOnce() {
        Map<Integer, JobPostActivity> listed = new LinkedHashMap<>();
        Map<Integer, String> texts = new LinkedHashMap<>();
        for (var job : List.of(job(2, "Java Engineer", "Build Java APIs."), job(3, "Data Analyst", "Build SQL dashboards."))) {
            listed.put(job.getJobPostId(), job);
            texts.put(job.getJobPostId(), AiJobSearchService.jobText(job));
        }
        var draft = new Draft(List.of(
                new Pick(3, "You know SQL.", "Build SQL dashboards"),
                new Pick(3, "Listed twice.", "Build SQL dashboards"),
                new Pick(9, "Not in the list.", "Build Java APIs"),
                new Pick(2, " ", "Build Java APIs"),
                new Pick(2, "Invented quote.", "Kubernetes clusters"),
                new Pick(2, "Your Java fits.", "build java APIs")), " ");
        var result = AiJobSearchService.verify(draft, listed, texts, false);
        assertThat(result.jobs()).extracting(Match::jobId).containsExactly(3, 2);
        assertThat(result.jobs().get(1).company()).isEqualTo("Northstar");
        assertThat(result.dropped()).isEqualTo(4);
        assertThat(result.note()).isEmpty();
        assertThat(result.considered()).isEqualTo(2);
    }

    @Test void searchSendsProfileResumeRequestAndJobsButNoPersonalDetails() {
        var prompt = new AtomicReference<Prompt>();
        var service = new AiJobSearchService(ChatClient.create(reply(prompt, """
                {"picks":[{"jobId":2,"reason":"Your Java skill fits this API work.","jobQuote":"Build Java APIs"},
                          {"jobId":1,"reason":"Made up.","jobQuote":"lead a team of 20"}],"note":""}""")), "test-model");
        var jobs = List.of(job(1, "Office Manager", "Run the front office."), job(2, "Java Engineer", "Build Java APIs."));
        var result = service.search(profile(), "remote please", "Aarav Sharma, 9876543210. Built Kafka pipelines.", jobs);
        assertThat(result.jobs()).extracting(Match::jobId).containsExactly(2);
        assertThat(result.dropped()).isEqualTo(1);
        assertThat(result.resumeUsed()).isTrue();
        String sent = prompt.get().getContents();
        assertThat(sent).contains("JOB 2", "Build Java APIs", "remote please", "Java (Intermediate, 3 years)", "Kafka pipelines", "Pune")
                .doesNotContain("Aarav", "Sharma", "9999999999", "9876543210", "1800000", "resume.pdf");
    }

    @Test void nothingToSearchWithAndNoJobsNeverCallTheModel() {
        var prompt = new AtomicReference<Prompt>();
        var service = new AiJobSearchService(ChatClient.create(reply(prompt, "{}")), "test-model");
        assertThatThrownBy(() -> service.search(new JobSeekerProfile(), " ", "", List.of(job(1, "Role", "Work."))))
                .isInstanceOfSatisfying(AssistantException.class, ex -> assertThat(ex.getStatus()).isEqualTo(400));
        var empty = service.search(profile(), "", "", List.of());
        assertThat(empty.jobs()).isEmpty();
        assertThat(empty.note()).isNotBlank();
        assertThat(prompt.get()).isNull();
        var unconfigured = new AiJobSearchService("", "test-model");
        assertThat(unconfigured.isConfigured()).isFalse();
        assertThatThrownBy(() -> unconfigured.search(profile(), "", "", List.of()))
                .isInstanceOfSatisfying(AssistantException.class, ex -> assertThat(ex.getStatus()).isEqualTo(503));
    }

    @Test void providerFailureIsReportedWithoutItsPayload() {
        ChatModel failing = p -> { throw new IllegalStateException("secret-key-123 leaked in provider message"); };
        var service = new AiJobSearchService(ChatClient.create(failing), "test-model");
        assertThatThrownBy(() -> service.search(profile(), "", "", List.of(job(1, "Role", "Work."))))
                .isInstanceOfSatisfying(AssistantException.class, ex -> {
                    assertThat(ex.getStatus()).isEqualTo(502);
                    assertThat(ex.getMessage()).doesNotContain("secret-key-123");
                });
    }

    private static ChatModel reply(AtomicReference<Prompt> captured, String json) {
        return prompt -> {
            captured.set(prompt);
            return new ChatResponse(List.of(new Generation(new AssistantMessage(json))));
        };
    }

    private static JobSeekerProfile profile() {
        var p = new JobSeekerProfile();
        p.setFirstName("Aarav"); p.setLastName("Sharma"); p.setPhoneNumber("9999999999");
        p.setExpectedCtc(new BigDecimal("1800000")); p.setResume("resume.pdf");
        p.setProfessionalHeadline("Backend developer"); p.setCity("Pune"); p.setCountry("India");
        p.setSkills(new ArrayList<>(List.of(new Skills(null, "Java", "Intermediate", "3", p))));
        return p;
    }

    private static JobPostActivity job(int id, String title, String description) {
        var j = new JobPostActivity();
        j.setJobPostId(id); j.setJobTitle(title); j.setDescriptionOfJob("<p>" + description + "</p>");
        j.setJobCompanyId(new JobCompany(null, "Northstar", ""));
        j.setJobLocationId(new JobLocation(null, "Pune", "Maharashtra", "India"));
        return j;
    }
}
