import { DatePipe } from '@angular/common';
import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router } from '@angular/router';

import { NotificationView } from '../core/models';
import { NotificationService } from '../core/notification.service';

@Component({
  selector: 'app-notification-bell',
  imports: [DatePipe],
  template: `
    <div class="bell">
      <button type="button" class="icon-button" (click)="toggle()" [attr.aria-expanded]="open()" aria-label="Notifications">
        <span aria-hidden="true">🔔</span>
        @if (unread() > 0) {
          <span class="bell-count" data-testid="unread-count">{{ unread() > 99 ? '99+' : unread() }}</span>
        }
      </button>
      @if (open()) {
        <div class="bell-panel" role="dialog" aria-label="Notifications">
          <div class="bell-head">
            <strong>Notifications</strong>
            <button type="button" class="link" (click)="markAllRead()" [disabled]="unread() === 0">Mark all read</button>
          </div>
          @for (n of items(); track n.id) {
            <button type="button" class="bell-item" [class.unread]="!n.read" (click)="openItem(n)">
              <span class="bell-title">{{ n.title }}</span>
              <span class="bell-msg">{{ n.message }}</span>
              <span class="bell-time">{{ n.createdAt | date: 'MMM d, HH:mm' }}</span>
            </button>
          } @empty {
            <p class="muted pad">You're all caught up.</p>
          }
        </div>
      }
    </div>
  `,
})
export class NotificationBellComponent {
  private readonly notifications = inject(NotificationService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly unread = signal(0);
  readonly open = signal(false);
  readonly items = signal<NotificationView[]>([]);

  constructor() {
    this.notifications
      .unreadCount$()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe((count) => this.unread.set(count));
  }

  toggle(): void {
    this.open.update((v) => !v);
    if (this.open()) {
      this.notifications.list().subscribe((list) => this.items.set(list));
    }
  }

  openItem(n: NotificationView): void {
    if (!n.read) {
      this.notifications.markRead(n.id).subscribe(() => {
        this.items.update((list) => list.map((x) => (x.id === n.id ? { ...x, read: true } : x)));
        this.unread.update((c) => Math.max(0, c - 1));
      });
    }
    this.open.set(false);
    if (n.campaignId) {
      this.router.navigate(['/campaigns', n.campaignId]);
    }
  }

  markAllRead(): void {
    this.notifications.markAllRead().subscribe(() => {
      this.items.update((list) => list.map((x) => ({ ...x, read: true })));
      this.unread.set(0);
    });
  }
}
