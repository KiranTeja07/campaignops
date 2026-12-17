import { Component, computed, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';

import { AuthService } from '../core/auth.service';
import { NotificationBellComponent } from './notification-bell.component';

@Component({
  selector: 'app-shell',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, NotificationBellComponent],
  template: `
    <header class="topbar">
      <a routerLink="/campaigns" class="brand">Campaign<span>Ops</span></a>
      <nav class="nav">
        <a routerLink="/campaigns" routerLinkActive="active" [routerLinkActiveOptions]="{ exact: true }">Campaigns</a>
        @if (canRequest()) {
          <a routerLink="/campaigns/new" routerLinkActive="active">New request</a>
        }
        @if (isApprover()) {
          <a routerLink="/approvals" routerLinkActive="active">Approvals</a>
        }
        @if (isAdmin()) {
          <a routerLink="/admin/rules" routerLinkActive="active">Approval rules</a>
          <a routerLink="/admin/templates" routerLinkActive="active">Campaign types</a>
        }
      </nav>
      <div class="topbar-right">
        <app-notification-bell />
        <div class="user-chip" [title]="user()?.email ?? ''">
          <span class="avatar">{{ initials() }}</span>
          <span class="user-meta">
            <strong>{{ user()?.displayName }}</strong>
            <small>{{ roleLabel() }}</small>
          </span>
        </div>
        <button type="button" class="btn btn-ghost" (click)="logout()">Sign out</button>
      </div>
    </header>
    <main class="container">
      <router-outlet />
    </main>
  `,
})
export class ShellComponent {
  private readonly auth = inject(AuthService);

  readonly user = this.auth.user;
  readonly isAdmin = computed(() => this.user()?.roles.includes('ADMIN') ?? false);
  readonly isApprover = computed(() => this.user()?.roles.includes('APPROVER') ?? false);
  readonly canRequest = computed(() => {
    const roles = this.user()?.roles ?? [];
    return roles.includes('REQUESTER') || roles.includes('ADMIN');
  });
  readonly initials = computed(() =>
    (this.user()?.displayName ?? '?')
      .split(' ')
      .map((p) => p.charAt(0))
      .join('')
      .slice(0, 2)
      .toUpperCase(),
  );
  readonly roleLabel = computed(() => {
    const u = this.user();
    if (!u) return '';
    const groups = u.approverGroups.length ? ` · ${u.approverGroups.join(', ')}` : '';
    return u.roles.map((r) => r.charAt(0) + r.slice(1).toLowerCase()).join(', ') + groups;
  });

  logout(): void {
    this.auth.logout();
  }
}
