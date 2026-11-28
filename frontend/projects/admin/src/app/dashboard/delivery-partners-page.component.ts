import { Component } from '@angular/core';
import { PageHeaderComponent } from '../shared/page-header.component';
import { DeliveryPartnerOverviewComponent } from './delivery-partner-overview.component';
import { IN_HOUSE_PARTNER_NAME } from '../shared/delivery-partner';

/**
 * Standalone ADMIN page for the "Orders by delivery partner" overview, reached
 * from the sidebar. It wraps the self-contained {@link DeliveryPartnerOverviewComponent}
 * (which loads its own data, period presets, and drill-downs) in the standard
 * page header so it reads like a first-class page rather than a dashboard widget.
 */
@Component({
  selector: 'admin-delivery-partners-page',
  standalone: true,
  imports: [PageHeaderComponent, DeliveryPartnerOverviewComponent],
  template: `
    <admin-page-header
      title="Delivery Partners"
      [subtitle]="subtitle"
      [breadcrumbs]="[{ label: 'Delivery Partners' }]"
    />
    <admin-delivery-partner-overview />
  `,
})
export class DeliveryPartnersPageComponent {
  protected readonly subtitle =
    `Orders split across QuikShipX, ${IN_HOUSE_PARTNER_NAME} and POS — in transit, delivered, cancelled, and money still to collect on delivery.`;
}
