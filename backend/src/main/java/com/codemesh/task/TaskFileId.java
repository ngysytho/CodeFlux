package com.codemesh.task;
import jakarta.persistence.*;
import java.io.Serializable;
import java.util.*;
@Embeddable
public class TaskFileId implements Serializable {
    @Column(name="task_id",nullable=false) public UUID taskId;
    @Column(name="file_id",nullable=false) public UUID fileId;
    protected TaskFileId() {}
    public TaskFileId(UUID task,UUID file) { taskId=task;fileId=file; }
    @Override public boolean equals(Object o) { return o instanceof TaskFileId k && Objects.equals(taskId,k.taskId) && Objects.equals(fileId,k.fileId); }
    @Override public int hashCode() { return Objects.hash(taskId,fileId); }
}
