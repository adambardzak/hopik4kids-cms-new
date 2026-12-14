package cz.hopik4kids.cms.familyapp;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Turns on scheduling for the family app's nightly jobs (first scheduled jobs in the CMS). */
@Configuration
@EnableScheduling
public class FamilyAppConfig {
}
