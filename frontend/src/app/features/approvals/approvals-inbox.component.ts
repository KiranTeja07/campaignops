import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { toApiError } from '../../core/api-error';
import { AuthService } from '../../core/auth.service';
import { CampaignService } from '../../core/campaign.service';
import { InboxItem } from '../../core/models';
import { HumanizePipe } from '../../shared/humanize.pipe';

@Component({
  selector: 'app-approvals-inbox',
  imports: [RouterLink, DatePipe, CurrencyPipe, HumanizePipe],
  template: `
    <div class="page-head">
      <div>
        <h1>Approvals</h1>
        <p class="muted">
          Requests currently waiting on {{ groups().length ? groups().join(', ') : 'your groups' }}. Oldest first.
        </p>
      </div>
      <button type="button" class="btn btn-ghost" (click)="load()">Refresh</button>
    </div>

    @if (error()) {
      <p class="alert alert-error" role="alert">{{ error() }}</p>
    }

    <div class="card table-card" [class.is-loading]="loading()">
      <table class="table" data-testid="inbox-table">
        <thead>
          <tr>
            <th>Ref</th>
            <th>Campaign</th>
            <th>Requested by</th>
            <th>Your step</th>
            <th class="num">Budget</th>
            <th>Submitted</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          @for (item of items(); track item.taskId) {
            <tr>
              <td class="mono">{{ item.reference }}</td>
              <td>
                <strong>{{ item.title }}</strong>
                <div class="muted small">{{ item.typeCode | humanize }} · {{ item.region }} · {{ item.priority | humanize }}</div>
              </td>
              <td>{{ item.ownerName }}</td>
              <td>
                <strong>{{ item.approverGroup }}</strong> (step {{ item.stepOrder }})
                <div class="muted small">{{ item.ruleName }}</div>
              </td>
              <td class="num">{{ item.budget | currency: 'USD' : 'symbol' : '1.0-0' }}</td>
              <td class="small">{{ item.submittedAt | date: 'MMM d, HH:mm' }}</td>
              <td><a class="btn btn-primary btn-sm" [routerLink]="['/campaigns', item.campaignId]">Review</a></td>
            </tr>
          } @empty {
            @if (!loading()) {
              <tr><td colspan="7" class="empty">Nothing is waiting for you. 🎉</td></tr>
            }
          }
        </tbody>
      </table>
    </div>
  `,
})
export class ApprovalsInboxComponent {
  private readonly campaigns = inject(CampaignService);
  private readonly auth = inject(AuthService);

  readonly items = signal<InboxItem[]>([]);
  readonly loading = signal(true);
  readonly error = signal<string | null>(null);
  readonly groups = signal<string[]>(this.auth.user()?.approverGroups ?? []);

  constructor() {
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.error.set(null);
    this.campaigns.inbox().subscribe({
      next: (items) => {
        this.items.set(items);
        this.loading.set(false);
      },
      error: (err) => {
        this.error.set(toApiError(err).message);
        this.loading.set(false);
      },
    });
  }
}
