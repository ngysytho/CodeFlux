package com.codemesh.collaboration.service;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.codemesh.collaboration.auth.*;
import com.codemesh.collaboration.config.GatewayProperties;
import com.codemesh.collaboration.crdt.*;
import com.codemesh.collaboration.persistence.*;
import com.codemesh.collaboration.websocket.GatewayException;
@Service @Transactional(timeout=5)
public class DocumentMutationService {
    public record Loaded(DocumentRepository.Row row,SequenceDocument document) {}
    public record Committed(UUID fileId,UUID operationId,String revision,boolean duplicate) {}
    public record View(SequenceDocument document,String revision,FileAuthorizationService.Permission permission) {}
    public record Replay(String head,List<UpdateRepository.Row> updates) {}
    private final FileAuthorizationService authorization;
    private final DocumentRepository documents;
    private final UpdateRepository updates;
    private final SnapshotRepository snapshots;
    private final CrdtEngine engine;
    private final CrdtEncoding encoding;
    private final GatewayProperties limits;
    public DocumentMutationService(FileAuthorizationService authorization,DocumentRepository documents,UpdateRepository updates,
            SnapshotRepository snapshots,CrdtEngine engine,CrdtEncoding encoding,GatewayProperties limits) {
        this.authorization=authorization;this.documents=documents;this.updates=updates;this.snapshots=snapshots;
        this.engine=engine;this.encoding=encoding;this.limits=limits;
    }
    private Loaded load(UUID file,boolean initialize) {
        var found=documents.lock(file);
        if(found.isEmpty()) {
            if(!initialize)throw new GatewayException("DOCUMENT_NOT_INITIALIZED",409);
            documents.initialize(file,encoding.state(new SequenceDocument()));found=documents.lock(file);
        }
        DocumentRepository.Row row=found.orElseThrow();SequenceDocument document=encoding.state(row.state());
        long cursor=row.checkpoint();
        for(UpdateRepository.Row update:updates.range(file,cursor,row.head(),limits.maxLogBatches()+1)) {
            if(update.revision()!=++cursor)throw new GatewayException("CORRUPT_DOCUMENT",409);
            var stored=encoding.batch(update.payload());
            if(!stored.actor().equals(update.actor()))throw new GatewayException("CORRUPT_DOCUMENT",409);
            document=engine.apply(document,stored.batch(),stored.actor(),"RESTORE".equals(update.origin()));
        }
        if(cursor!=row.head() || !document.text().equals(row.text()))throw new GatewayException("CORRUPT_DOCUMENT",409);
        return new Loaded(row,document);
    }
    public View view(Identity identity,UUID file) {
        var permission=authorization.lock(identity,file,false);Loaded loaded=load(file,!permission.archived());
        return new View(loaded.document(),Long.toString(loaded.row().head()),permission);
    }
    public Replay replay(Identity identity,UUID file,long after) {
        authorization.lock(identity,file,false);DocumentRepository.Row row=documents.lock(file).orElseThrow(()->new GatewayException("DOCUMENT_NOT_INITIALIZED",409));
        if(after<0 || after>row.head())throw new GatewayException("INVALID_REVISION",409);
        return new Replay(Long.toString(row.head()),updates.range(file,after,row.head(),16));
    }
    public Committed commit(Identity identity,UUID file,UUID operation,EditBatch batch) {
        identity.requireCurrent();authorization.lock(identity,file,true);
        if(operation==null || operation.equals(AtomId.SERVER_ACTOR) || batch.ops().isEmpty() || batch.ops().size()>limits.maxOps())throw GatewayException.invalid();
        Loaded loaded=load(file,true);var stored=new CrdtEncoding.StoredBatch(1,identity.userId(),null,batch.ops());byte[] canonical=encoding.bytes(stored);
        if(canonical.length>limits.maxFrameBytes())throw GatewayException.limit();
        var prior=updates.operation(file,operation);
        if(prior.isPresent()) {
            var update=prior.get();
            if(!update.actor().equals(identity.userId()) || !"USER".equals(update.origin()) || !Arrays.equals(update.payload(),canonical))throw new GatewayException("OPERATION_ID_REUSED",409);
            return new Committed(file,operation,Long.toString(update.revision()),true);
        }
        SequenceDocument changed=engine.apply(loaded.document(),batch,identity.userId(),false);
        return persist(identity,file,operation,"USER",stored,changed,loaded.row());
    }
    private Committed persist(Identity identity,UUID file,UUID operation,String origin,CrdtEncoding.StoredBatch batch,SequenceDocument changed,DocumentRepository.Row before) {
        identity.requireCurrent();if(updates.count(file)>=limits.maxLogBatches())throw GatewayException.limit();
        long next;try{next=Math.incrementExact(before.head());}catch(ArithmeticException ex){throw GatewayException.limit();}
        byte[] state=encoding.state(changed);
        // Re-read the serialization before publishing a checkpoint; tombstones and identities must round-trip.
        if(!encoding.state(state).canonicalAtoms().equals(changed.canonicalAtoms()))throw new GatewayException("CHECKPOINT_MISMATCH",409);
        updates.insert(file,next,operation,identity.userId(),origin,encoding.bytes(batch));
        documents.advance(file,next,changed.text(),state,next-before.checkpoint()>=200);
        return new Committed(file,operation,Long.toString(next),false);
    }
    public SnapshotRepository.Snapshot snapshot(Identity identity,UUID file,String label) {
        authorization.lock(identity,file,true);
        if(label==null || label.isBlank() || label.length()>150)throw GatewayException.invalid();
        Loaded loaded=load(file,true);return snapshots.create(file,loaded.row().head(),loaded.document().text(),label.strip(),identity.userId());
    }
    public Committed restore(Identity identity,UUID file,UUID snapshotId,long expected,UUID operation) {
        authorization.lock(identity,file,true);
        if(expected<0 || operation==null || operation.equals(AtomId.SERVER_ACTOR))throw GatewayException.invalid();
        Loaded loaded=load(file,true);var command=new CrdtEncoding.Restore(snapshotId,expected);
        var prior=updates.operation(file,operation);
        if(prior.isPresent()) {
            var row=prior.get();var stored=encoding.batch(row.payload());
            if(!row.actor().equals(identity.userId()) || !"RESTORE".equals(row.origin()) || !command.equals(stored.restore()))throw new GatewayException("OPERATION_ID_REUSED",409);
            return new Committed(file,operation,Long.toString(row.revision()),true);
        }
        if(loaded.row().head()!=expected)throw new GatewayException("STALE_REVISION",409);
        String text=snapshots.get(file,snapshotId).content();
        EditBatch batch=engine.restore(loaded.document(),text,operation,limits.maxRestoreOps());
        SequenceDocument changed=engine.apply(loaded.document(),batch,identity.userId(),true);
        return persist(identity,file,operation,"RESTORE",new CrdtEncoding.StoredBatch(1,identity.userId(),command,batch.ops()),changed,loaded.row());
    }
    public void checkpoint(UUID file) {
        authorization.lock(null,file,false);Loaded loaded=load(file,true);
        if(loaded.row().head()==loaded.row().checkpoint())return;
        byte[] state=encoding.state(loaded.document());
        if(!encoding.state(state).canonicalAtoms().equals(loaded.document().canonicalAtoms()))throw new GatewayException("CHECKPOINT_MISMATCH",409);
        documents.checkpoint(file,loaded.row().head(),state);
    }
    public void initialize(UUID file) {authorization.lock(null,file,false);load(file,true);}
}
