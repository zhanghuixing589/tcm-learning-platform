package cn.tcm.platform.source.domain;

import cn.tcm.platform.source.domain.SourceProcessing.Lease;

public interface ProcessingLeaseGuard {
    boolean validLease(Lease lease);
}
