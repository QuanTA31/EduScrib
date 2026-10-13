package org.example.be.entity.finance;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

@Getter
@Setter
@Entity
@Table(schema = "finance", name = "tuition_invoice_lines")
public class TuitionInvoiceLine extends BaseEntity {

    public enum Type { MONTHLY_FEE, SESSION_FEE, PACKAGE_FEE, SESSION_ADJUSTMENT, SURCHARGE, DISCOUNT, OTHER }

    @Column(name = "invoice_id", nullable = false)
    private Long invoiceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "line_type", nullable = false, length = 30)
    private Type lineType;

    @Column(nullable = false, length = 300)
    private String description;

    @Column(nullable = false)
    private int quantity = 1;

    @Column(name = "unit_amount", nullable = false)
    private long unitAmount;

    /** Negative for discounts. */
    @Column(name = "line_amount", nullable = false)
    private long lineAmount;

    @Column(name = "related_adjustment_id")
    private Long relatedAdjustmentId;

    @Column(name = "related_discount_id")
    private Long relatedDiscountId;

    @Column(name = "related_class_discount_id")
    private Long relatedClassDiscountId;

    @Column(name = "related_surcharge_id")
    private Long relatedSurchargeId;

    /** Payment that triggered an early-payment discount line; such a line is removed when payments are voided. */
    @Column(name = "related_payment_id")
    private Long relatedPaymentId;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;
}
