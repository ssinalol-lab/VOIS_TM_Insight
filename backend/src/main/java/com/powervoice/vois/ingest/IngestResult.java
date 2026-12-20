package com.powervoice.vois.ingest;

import com.powervoice.vois.media.MediaInfo;
import java.util.UUID;

public record IngestResult(String jobId, String callId, UUID mediaId, String status, int priority, boolean duplicate, MediaInfo media) {}
