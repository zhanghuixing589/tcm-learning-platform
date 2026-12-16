package cn.tcm.platform.qa.infrastructure;

import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.util.UUID;

/** Transport only. Returning SENT never means the business job succeeded. */
public final class IndexDispatchRelay {
    @FunctionalInterface public interface Publisher {String publish(IndexDispatchRepository.Publication publication);}
    public enum Result {EMPTY,SENT,STALE,DEGRADED}
    private final IndexDispatchRepository repository;private final Publisher publisher;
    private final String configHash,owner=UUID.randomUUID().toString();
    public IndexDispatchRelay(IndexDispatchRepository repository,Publisher publisher,String configHash){
        if(configHash==null||!configHash.matches("[a-f0-9]{64}"))throw new IllegalArgumentException("Index relay requires a configured hash");
        this.repository=repository;this.publisher=publisher;this.configHash=configHash;
    }
    public Result tick(){
        if(TransactionSynchronizationManager.isActualTransactionActive())throw new IllegalStateException("Redis publication cannot run inside a business transaction");
        var lease=repository.claim(owner,configHash);if(lease==null)return Result.EMPTY;
        String streamId;
        try {streamId=publisher.publish(lease);}catch(RuntimeException e){repository.failed(lease);return Result.DEGRADED;}
        // SQL confirmation failure leaves the publication lease intact for bounded replay.
        return repository.sent(lease,streamId)?Result.SENT:Result.STALE;
    }
}
