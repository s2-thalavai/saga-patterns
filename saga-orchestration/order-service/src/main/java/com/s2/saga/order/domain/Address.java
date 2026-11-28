package com.s2.saga.order.domain;

import com.s2.saga.common.contract.ShippingAddress;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public class Address {

    @Column(name = "ship_line1", nullable = false, length = 200)
    private String line1;

    @Column(name = "ship_city", nullable = false, length = 100)
    private String city;

    @Column(name = "ship_pincode", nullable = false, length = 10)
    private String pincode;

    protected Address() {
    }

    public Address(String line1, String city, String pincode) {
        this.line1 = line1;
        this.city = city;
        this.pincode = pincode;
    }

    public ShippingAddress toContract() {
        return new ShippingAddress(line1, city, pincode);
    }

    public String getLine1() { return line1; }
    public String getCity() { return city; }
    public String getPincode() { return pincode; }
}
