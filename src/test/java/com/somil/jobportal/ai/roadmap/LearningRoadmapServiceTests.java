package com.somil.jobportal.ai.roadmap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import com.somil.jobportal.ai.roadmap.LearningRoadmapService.Draft;
import com.somil.jobportal.ai.roadmap.LearningRoadmapService.Phase;
import com.somil.jobportal.entity.JobSeekerProfile;
import com.somil.jobportal.entity.Skills;
import com.somil.jobportal.services.AiAssistantService.AssistantException;

class LearningRoadmapServiceTests {
    static final String PROFILE = "Headline: Backend developer\nSkills: Java (Intermediate, 3 years); SQL";

    @Test void verifyKeepsOnlyStrengthsFromTheProfileAndStripsLinks() {
        var phases = new ArrayList<Phase>();
        for (int i = 0; i < 8; i++)
            phases.add(new Phase("Phase " + i, "1-2", "Read https://made.up/guide carefully", List.of("a", "b", "c", "d", "e", "f", " "), "Ship it"));
        phases.add(1, new Phase(" ", "3", "No title", List.of("x"), ""));
        var roadmap = LearningRoadmapService.verify(new Draft("Path summary", List.of("Java", "Kubernetes", "sql"), phases, "Apply early"),
                PROFILE, "Senior backend engineer", 5, 8);
        assertThat(roadmap.strengths()).containsExactly("Java", "sql");
        assertThat(roadmap.phases()).hasSize(LearningRoadmapService.MAX_PHASES)
                .allSatisfy(p -> assertThat(p.steps()).hasSize(LearningRoadmapService.MAX_STEPS));
        assertThat(roadmap.phases().get(0).focus()).isEqualTo("Read carefully").doesNotContain("http");
        assertThat(roadmap.goal()).isEqualTo("Senior backend engineer");
    }

    @Test void buildSendsProfileAndGoalButNoPersonalDetails() {
        var prompt = new AtomicReference<Prompt>();
        var service = new LearningRoadmapService(ChatClient.create(reply(prompt, """
                {"summary":"Deepen Java, then add cloud.","strengths":["Java"],
                 "phases":[{"title":"Spring Boot depth","weeks":"1-3","focus":"Build an API.","steps":["Build a REST API"],"outcome":"A deployed API"}],
                 "tip":"Apply as you go."}""")), "test-model");
        var roadmap = service.build(profile(), " ", 5, 8);
        assertThat(roadmap.goal()).as("defaults to the desired role").isEqualTo("Senior backend engineer");
        assertThat(roadmap.phases()).extracting(Phase::title).containsExactly("Spring Boot depth");
        String sent = prompt.get().getContents();
        assertThat(sent).contains("Senior backend engineer", "Java (Intermediate, 3 years)", "5 hours a week for 8 weeks")
                .doesNotContain("Aarav", "9999999999", "1800000", "resume.pdf", "Pune");
    }

    @Test void noGoalNoPhasesAndMissingKeyAreErrors() {
        var prompt = new AtomicReference<Prompt>();
        var empty = new LearningRoadmapService(ChatClient.create(reply(prompt, "{\"phases\":[]}")), "test-model");
        assertThatThrownBy(() -> empty.build(new JobSeekerProfile(), "", 5, 8))
                .isInstanceOfSatisfying(AssistantException.class, ex -> assertThat(ex.getStatus()).isEqualTo(400));
        assertThat(prompt.get()).as("no goal, no call").isNull();
        assertThatThrownBy(() -> empty.build(profile(), "Data engineer", 5, 8))
                .isInstanceOfSatisfying(AssistantException.class, ex -> assertThat(ex.getStatus()).isEqualTo(502));
        assertThatThrownBy(() -> new LearningRoadmapService("", "test-model").build(profile(), "x", 5, 8))
                .isInstanceOfSatisfying(AssistantException.class, ex -> assertThat(ex.getStatus()).isEqualTo(503));
    }

    private static ChatModel reply(AtomicReference<Prompt> captured, String json) {
        return prompt -> {
            captured.set(prompt);
            return new ChatResponse(List.of(new Generation(new AssistantMessage(json))));
        };
    }

    private static JobSeekerProfile profile() {
        var p = new JobSeekerProfile();
        p.setFirstName("Aarav"); p.setPhoneNumber("9999999999"); p.setExpectedCtc(new BigDecimal("1800000"));
        p.setResume("resume.pdf"); p.setCity("Pune"); p.setProfessionalHeadline("Backend developer");
        p.setDesiredJobTitle("Senior backend engineer");
        p.setSkills(new ArrayList<>(List.of(new Skills(null, "Java", "Intermediate", "3", p))));
        return p;
    }
}
