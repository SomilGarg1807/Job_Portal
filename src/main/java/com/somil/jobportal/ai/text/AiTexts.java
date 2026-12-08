package com.somil.jobportal.ai.text;

import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.util.StringUtils;

import com.somil.jobportal.ai.EmbeddingStrategy;
import com.somil.jobportal.entity.JobCompany;
import com.somil.jobportal.entity.JobLocation;
import com.somil.jobportal.entity.JobSeekerProfile;

/** Text the chat features send about a person or a job. Name, contact details and pay never appear here. */
public final class AiTexts {
    private AiTexts() { }

    /** What a job seeker sends about themselves: the embedding fields plus where and how they want to work. */
    public static String seeker(JobSeekerProfile p) {
        String relocate = p.getWillingToRelocate() == null ? null : p.getWillingToRelocate() ? "yes" : "no";
        return lines(EmbeddingTexts.candidate(EmbeddingStrategy.CANDIDATE_PROFILE_V1, p, 4000),
                field("Current company", p.getCurrentCompany()),
                field("Based in", join(p.getCity(), p.getState(), p.getCountry())),
                field("Preferred job location", join(p.getPreferredJobCity(), p.getPreferredJobState(), p.getPreferredJobCountry())),
                field("Other preferred locations", p.getPreferredLocations()),
                field("Willing to relocate", relocate));
    }

    public static String location(JobLocation location) {
        return location == null ? "" : join(location.getCity(), location.getState(), location.getCountry());
    }

    public static String company(JobCompany company) {
        return company == null ? "" : Objects.toString(company.getName(), "").trim();
    }

    public static String join(String... parts) {
        return Stream.of(parts).filter(StringUtils::hasText).map(String::trim).collect(Collectors.joining(", "));
    }

    public static String field(String label, String value) {
        return StringUtils.hasText(value) ? label + ": " + value.trim() : null;
    }

    public static String lines(String... parts) {
        return Stream.of(parts).filter(StringUtils::hasText).collect(Collectors.joining("\n"));
    }

    /** Model output shown to a person is kept to a readable length. */
    public static String clip(String value, int max) {
        String text = Objects.toString(value, "").trim();
        return text.length() <= max ? text : text.substring(0, max) + "…";
    }
}
