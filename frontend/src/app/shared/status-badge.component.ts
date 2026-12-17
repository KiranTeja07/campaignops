import { Component, input } from '@angular/core';

import { HumanizePipe } from './humanize.pipe';

@Component({
  selector: 'app-status-badge',
  imports: [HumanizePipe],
  template: `<span class="badge" [class]="'badge badge-' + status().toLowerCase()">{{ status() | humanize }}</span>`,
})
export class StatusBadgeComponent {
  readonly status = input.required<string>();
}
