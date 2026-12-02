package com.mynx.myca500.patient_forms.dto.response;

import com.mynx.myca500.patient_forms.enums.RecipientOrigin;
import com.mynx.myca500.patient_forms.model.LookupUsage;

import java.time.LocalDate;
import java.util.List;

public record RecipientSearchResponse(
        List<Match> matches,
        Source source,
        boolean emrSearchAvailable,
        Long emrTotalCount,
        boolean refineWithDob,
        LookupUsage lookups) {

    public enum Source { SAVED, EMR }

    /** One row of the match dropdown (RS5). {@code sourceId} is the EMR's MRN or patient id. */
    public record Match(String recipientId, String firstName, String lastName, LocalDate dob, String email,
                        String phoneNumber, String sourceId, RecipientOrigin origin) {
    }
}
