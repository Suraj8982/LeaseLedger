package com.leaseledger.lease;

public enum LeaseStatus {
    ACTIVE,
    /** Ended early by the manager. */
    TERMINATED,
    /** Ran its full term. Set by LeaseExpiryJob. */
    ENDED
}
