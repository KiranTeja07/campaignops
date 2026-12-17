import { Routes } from '@angular/router';

import { authGuard, roleGuard } from './core/guards';
import { LoginComponent } from './features/auth/login.component';
import { ShellComponent } from './layout/shell.component';

export const routes: Routes = [
  { path: 'login', component: LoginComponent, title: 'Sign in · CampaignOps' },
  {
    path: '',
    component: ShellComponent,
    canActivate: [authGuard],
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'campaigns' },
      {
        path: 'campaigns',
        title: 'Campaigns · CampaignOps',
        loadComponent: () => import('./features/campaigns/campaign-list.component').then((m) => m.CampaignListComponent),
      },
      {
        path: 'campaigns/new',
        title: 'New request · CampaignOps',
        canActivate: [roleGuard('REQUESTER', 'ADMIN')],
        loadComponent: () => import('./features/campaigns/campaign-form.component').then((m) => m.CampaignFormComponent),
      },
      {
        path: 'campaigns/:id/edit',
        title: 'Edit request · CampaignOps',
        loadComponent: () => import('./features/campaigns/campaign-form.component').then((m) => m.CampaignFormComponent),
      },
      {
        path: 'campaigns/:id',
        title: 'Campaign · CampaignOps',
        loadComponent: () => import('./features/campaigns/campaign-detail.component').then((m) => m.CampaignDetailComponent),
      },
      {
        path: 'approvals',
        title: 'Approvals · CampaignOps',
        canActivate: [roleGuard('APPROVER')],
        loadComponent: () => import('./features/approvals/approvals-inbox.component').then((m) => m.ApprovalsInboxComponent),
      },
      {
        path: 'admin/rules',
        title: 'Approval rules · CampaignOps',
        canActivate: [roleGuard('ADMIN')],
        loadComponent: () => import('./features/admin/approval-rules.component').then((m) => m.ApprovalRulesComponent),
      },
      {
        path: 'admin/templates',
        title: 'Campaign types · CampaignOps',
        canActivate: [roleGuard('ADMIN')],
        loadComponent: () => import('./features/admin/form-templates.component').then((m) => m.FormTemplatesComponent),
      },
    ],
  },
  { path: '**', redirectTo: 'campaigns' },
];
