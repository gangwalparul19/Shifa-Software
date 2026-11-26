package com.shifa.oms.order;

import com.shifa.oms.common.ValidationException;

import java.util.Locale;

/**
 * Who physically fulfils an order: the QuikShipX courier, Shifa's own in-house
 * team ("Ishika Enterprise"), or the shop counter (POS). Every order belongs to
 * exactly one of the three.
 *
 * <p>This is the SINGLE definition of that split. The "Orders by delivery partner"
 * dashboard, the live in-house tracker and the Orders-list <em>Delivery partner</em>
 * filter all use it, so the number on a dashboard card is always the number of rows
 * the card opens. The rule, in order:
 * <ol>
 *   <li>{@code deliveryMethod = STORE_PICKUP} is POS;</li>
 *   <li>{@code deliveryMethod = QUIKSHIPX} is QuikShipX;</li>
 *   <li>{@code source = STORE} (a store sale that still carries the in-house method) is POS;</li>
 *   <li>everything else is in-house.</li>
 * </ol>
 *
 * <p>{@code OrderListSpecifications#deliveryPartner} and
 * {@code InHouseQueryRepository} express the same rule in SQL; keep the three in step.
 */
public enum DeliveryPartner {

    QUIKSHIPX("QuikShipX"),
    IN_HOUSE("In-house (Ishika Enterprise)"),
    POS("POS / Store");

    private final String label;

    DeliveryPartner(String label) {
        this.label = label;
    }

    /** Human label used on the dashboard. */
    public String label() {
        return label;
    }

    /** The partner an order belongs to. */
    public static DeliveryPartner of(OrderEntity order) {
        if (order.getDeliveryMethod() == DeliveryMethod.STORE_PICKUP) {
            return POS;
        }
        if (order.getDeliveryMethod() == DeliveryMethod.QUIKSHIPX) {
            return QUIKSHIPX;
        }
        if (order.getSource() == OrderSource.STORE) {
            return POS;
        }
        return IN_HOUSE;
    }

    /**
     * Parses the {@code deliveryPartner} request parameter. Blank means "no filter"
     * (null). An unknown value is a 400, so a typo can never silently show every order.
     */
    public static DeliveryPartner parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new ValidationException(
                    "Unknown delivery partner '" + raw + "'. Use QUIKSHIPX, IN_HOUSE or POS.");
        }
    }
}
