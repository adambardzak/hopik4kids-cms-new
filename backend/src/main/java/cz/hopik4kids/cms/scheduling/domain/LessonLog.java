package cz.hopik4kids.cms.scheduling.domain;

import cz.hopik4kids.cms.kernel.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;

@Entity
@Table(name = "lesson_log")
public class LessonLog extends BaseEntity {

    @Column(name = "program_id", nullable = false)
    private String programId;

    @Column(name = "lesson_date", nullable = false)
    private LocalDate lessonDate;

    @Column(name = "topic")
    private String topic;

    @Column(name = "summary", columnDefinition = "text")
    private String summary;

    @Column(name = "worked", columnDefinition = "text")
    private String worked;

    @Column(name = "not_worked", columnDefinition = "text")
    private String notWorked;

    @Column(name = "author_id")
    private String authorId;

    public String getProgramId() {
        return programId;
    }

    public void setProgramId(String programId) {
        this.programId = programId;
    }

    public LocalDate getLessonDate() {
        return lessonDate;
    }

    public void setLessonDate(LocalDate lessonDate) {
        this.lessonDate = lessonDate;
    }

    public String getTopic() {
        return topic;
    }

    public void setTopic(String topic) {
        this.topic = topic;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    public String getWorked() {
        return worked;
    }

    public void setWorked(String worked) {
        this.worked = worked;
    }

    public String getNotWorked() {
        return notWorked;
    }

    public void setNotWorked(String notWorked) {
        this.notWorked = notWorked;
    }

    public String getAuthorId() {
        return authorId;
    }

    public void setAuthorId(String authorId) {
        this.authorId = authorId;
    }
}
