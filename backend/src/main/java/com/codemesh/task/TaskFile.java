package com.codemesh.task;
import jakarta.persistence.*;
import java.util.UUID;
@Entity @Table(name="task_files")
public class TaskFile {
    @EmbeddedId public TaskFileId id;
    @Column(name="workspace_id",nullable=false) public UUID workspaceId;
    protected TaskFile() {}
    public TaskFile(UUID workspace,UUID task,UUID file) { workspaceId=workspace;id=new TaskFileId(task,file); }
}
