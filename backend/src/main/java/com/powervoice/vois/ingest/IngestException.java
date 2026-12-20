package com.powervoice.vois.ingest;

public class IngestException extends RuntimeException {
    private final int status;
    public IngestException(int status, String msg) { super(msg); this.status = status; }
    public int status() { return status; }
}
