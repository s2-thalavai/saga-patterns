package com.s2.saga.orchestrator.domain;

import com.s2.saga.common.contract.ShippingAddress;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public class SagaAddress {

    @Column(name = "ship_line1", nullable = false, length = 200)
    private String line1;

    @Column(name = "ship_city", nullable = false, length = 100)
    private String city;

    @Column(name = "ship_pincode", nullable = false, length = 10)
    private String pincode;

    protected SagaAddress() {
    }

    public static SagaAddress from(ShippingAddress a) {
        SagaAddress s = new SagaAddress();
        s.line1 = a.line1();
        s.city = a.city();
        s.pincode = a.pincode();
        return s;
    }

    public ShippingAddress toContract() {
        return new ShippingAddress(line1, city, pincode);
    }
}
