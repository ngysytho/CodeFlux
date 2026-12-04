package com.codemesh.collaboration;
import java.util.UUID;
import com.codemesh.file.WorkspaceFile;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface DocumentSnapshotRepository extends JpaRepository<DocumentSnapshot,UUID> {
    @Query("""
        select s from DocumentSnapshot s where s.fileId=:file
        and exists (select f.id from WorkspaceFile f where f.id=s.fileId
            and f.workspaceId=:workspace and f.type=:fileType and f.deletedAt is null)
        order by s.createdAt desc,s.id
        """)
    Page<DocumentSnapshot> history(@Param("workspace") UUID workspace,@Param("file") UUID file,@Param("fileType") WorkspaceFile.Type fileType,Pageable pageable);
}
