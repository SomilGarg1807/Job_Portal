package com.somil.jobportal.ai.talent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import com.somil.jobportal.ai.talent.CandidateSuggestionService.Spec;
import com.somil.jobportal.ai.talent.CandidateSuggestionService.Suggestion;
import com.somil.jobportal.entity.JobPostActivity;
import com.somil.jobportal.entity.JobSeekerApply;
import com.somil.jobportal.entity.JobSeekerProfile;
import com.somil.jobportal.entity.Skills;
import com.somil.jobportal.services.AiAssistantService.AssistantException;

class CandidateSuggestionServiceTests {

    @Test void limitsAreCheckedHereAndUnstatedValuesPass() {
        var spec = new Spec("Java developer", "Java", 2, 6, new BigDecimal("20"), "INR", null, null, "Pune, India", 30, null);
        assertThat(CandidateSuggestionService.meets(spec, person(1, "Aarav", "Java", "3", "18", "INR", 15, "Pune"))).isTrue();
        assertThat(CandidateSuggestionService.meets(spec, person(2, "Maya", "Java", "3", "25", "INR", 15, "Pune"))).as("over budget").isFalse();
        assertThat(CandidateSuggestionService.meets(spec, person(3, "Ravi", "Java", "3", "25", "USD", 15, "Pune"))).as("other currency").isTrue();
        assertThat(CandidateSuggestionService.meets(spec, person(4, "Lena", "Java", "1", "18", "INR", 15, "Pune"))).as("too junior").isFalse();
        assertThat(CandidateSuggestionService.meets(spec, person(5, "Omar", "Java", "3", "18", "INR", 90, "Pune"))).as("long notice").isFalse();
        assertThat(CandidateSuggestionService.meets(spec, person(6, "Zoe", "Java", "3", "18", "INR", 15, "Mumbai"))).as("elsewhere").isFalse();
        var relocates = person(7, "Ivy", "Java", "3", "18", "INR", 15, "Mumbai");
        relocates.setWillingToRelocate(true);
        assertThat(CandidateSuggestionService.meets(spec, relocates)).isTrue();
        assertThat(CandidateSuggestionService.meets(spec, person(8, "Sam", "Java", null, null, null, null, null))).as("nothing stated").isTrue();
        var remote = new Spec(null, null, null, null, null, null, null, "Remote-Only", "Pune", null, null);
        assertThat(CandidateSuggestionService.meets(remote, person(9, "Ana", "Java", "3", null, null, null, "Mumbai"))).as("remote role").isTrue();
    }

    @Test void suggestSendsOnlyPseudonymousSummariesAndKeepsQuotedPicks() {
        var prompt = new AtomicReference<Prompt>();
        var service = new CandidateSuggestionService(ChatClient.create(reply(prompt, """
                {"picks":[{"candidate":1,"reason":"Strong Java background.","quote":"Java (Intermediate, 3 years)"},
                          {"candidate":2,"reason":"Invented.","quote":"10 years of Rust"},
                          {"candidate":9,"reason":"Not listed.","quote":"Java"}],"note":""}""")), "test-model");
        var aarav = person(1, "Aarav", "Java", "3", "18", "INR", 15, "Pune");
        var maya = person(2, "Maya", "Python", "4", "30", "INR", 15, "Pune");
        var sam = person(3, "Sam", "Go", "2", "12", "INR", 15, "Pune");
        var job = job(10, "Java Engineer");
        var spec = new Spec(null, "Java, Spring Boot", 1, null, new BigDecimal("20"), "INR", "Full-Time", "Partial-Remote", "Pune", null, "fintech");
        var result = service.suggest(spec, job, List.of(apply(aarav, job), apply(maya, job), apply(sam, job(11, "Go Engineer")), apply(aarav, job(12, "Platform Engineer"))));
        assertThat(result.candidates()).extracting(Suggestion::candidateId).containsExactly(1);
        Suggestion first = result.candidates().get(0);
        assertThat(first.name()).isEqualTo("Aarav Example");
        assertThat(first.expectedPay()).isEqualTo("18 INR");
        assertThat(first.appliedTo()).containsExactly("Java Engineer", "Platform Engineer");
        assertThat(result.filteredOut()).as("Maya is over budget").isEqualTo(1);
        assertThat(result.considered()).isEqualTo(2);
        assertThat(result.dropped()).isEqualTo(2);
        String sent = prompt.get().getContents();
        assertThat(sent).contains("CANDIDATE 1", "CANDIDATE 2", "Java (Intermediate, 3 years)", "Role: Java Engineer",
                        "Must-have skills: java, spring boot", "Build secure Java APIs", "fintech")
                .doesNotContain("Aarav", "Sam", "Example", "Pune", "INR", "9999999999");
    }

    @Test void nothingToMatchNeverCallsTheModel() {
        var prompt = new AtomicReference<Prompt>();
        var service = new CandidateSuggestionService(ChatClient.create(reply(prompt, "{}")), "test-model");
        var blank = new Spec(null, null, null, null, null, null, null, null, null, null, null);
        assertThatThrownBy(() -> service.suggest(blank, null, List.of()))
                .isInstanceOfSatisfying(AssistantException.class, ex -> assertThat(ex.getStatus()).isEqualTo(400));
        var spec = new Spec("Java developer", null, null, null, null, null, null, null, null, null, null);
        assertThat(service.suggest(spec, null, List.of()).note()).contains("No one has applied");
        var strict = new Spec("Java developer", null, 10, null, null, null, null, null, null, null, null);
        var job = job(10, "Java Engineer");
        var result = service.suggest(strict, null, List.of(apply(person(1, "Aarav", "Java", "3", null, null, null, null), job)));
        assertThat(result.filteredOut()).isEqualTo(1);
        assertThat(result.note()).contains("relaxing");
        assertThat(prompt.get()).isNull();
        assertThatThrownBy(() -> new CandidateSuggestionService("", "test-model").suggest(spec, null, List.of()))
                .isInstanceOfSatisfying(AssistantException.class, ex -> assertThat(ex.getStatus()).isEqualTo(503));
    }

    @Test void shortlistPutsMustHaveSkillsFirst() {
        var java = person(1, "A", "Java", "3", null, null, null, null);
        var python = person(2, "B", "Python", "3", null, null, null, null);
        var spec = new Spec("Data engineer", "python", null, null, null, null, null, null, null, null, null);
        var applicants = CandidateSuggestionService.applicants(List.of(apply(java, job(1, "X")), apply(python, job(1, "X"))));
        assertThat(CandidateSuggestionService.shortlist(spec, List.copyOf(applicants.values())))
                .extracting(a -> a.profile().getUserAccountId()).containsExactly(2, 1);
    }

    private static ChatModel reply(AtomicReference<Prompt> captured, String json) {
        return prompt -> {
            captured.set(prompt);
            return new ChatResponse(List.of(new Generation(new AssistantMessage(json))));
        };
    }

    private static JobSeekerProfile person(int id, String name, String skill, String years, String pay, String currency, Integer notice, String city) {
        var p = new JobSeekerProfile();
        p.setUserAccountId(id); p.setFirstName(name); p.setLastName("Example"); p.setPhoneNumber("9999999999");
        p.setProfessionalHeadline(skill + " developer");
        if (years != null) p.setTotalExperienceYears(new BigDecimal(years));
        if (pay != null) p.setExpectedCtc(new BigDecimal(pay));
        p.setCompensationCurrency(currency); p.setNoticePeriodDays(notice); p.setCity(city);
        p.setSkills(new ArrayList<>(List.of(new Skills(null, skill, "Intermediate", years == null ? "" : years, p))));
        return p;
    }

    private static JobPostActivity job(int id, String title) {
        var j = new JobPostActivity();
        j.setJobPostId(id); j.setJobTitle(title);
        j.setDescriptionOfJob("<p>Build secure Java APIs and deploy services on AWS.</p>");
        return j;
    }

    private static JobSeekerApply apply(JobSeekerProfile p, JobPostActivity job) {
        return new JobSeekerApply(null, p, job, new Date(), "");
    }
}
