package com.mynx.myca500.patient_forms.enums;

/**
 * How a form link reaches its recipient.
 * EMAIL: the link is emailed to the recipient (and also returned to staff).
 * LINK: the link is only returned to staff; no email is sent.
 */
public enum DeliveryMethod {
    EMAIL,
    LINK
}
