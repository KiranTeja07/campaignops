import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import {
  BehaviorSubject,
  catchError,
  combineLatest,
  debounceTime,
  distinctUntilChanged,
  map,
  of,
  startWith,
  switchMap,
  tap,
} from 'rxjs';

import { AdminService } from '../../core/admin.service';
import { toApiError } from '../../core/api-error';
import { AuthService } from '../../core/auth.service';
import { CampaignService } from '../../core/campaign.service';
import {
  CAMPAIGN_STATUSES,
  CampaignFilter,
  CampaignStatus,
  CampaignSummary,
  DashboardSummary,
  FormTemplate,
  Page,
  REGIONS,
  Region,
} from '../../core/models';
import { HumanizePipe } from '../../shared/humanize.pipe';
import { StatusBadgeComponent } from '../../shared/status-badge.component';

interface SortState {
  sort: string;
  dir: 'asc' | 'desc';
}

interface FilterValue {
  q: string;
  status: CampaignStatus | '';
  type: string;
  region: Region | '';
  mine: boolean;
}

export const PAGE_SIZE = 10;

@Component({
  selector: 'app-campaign-list',
  imports: [ReactiveFormsModule, RouterLink, DatePipe, CurrencyPipe, HumanizePipe, StatusBadgeComponent],
  templateUrl: './campaign-list.component.html',
})
export class CampaignListComponent {
  private readonly campaigns = inject(CampaignService);
  private readonly admin = inject(AdminService);
  private readonly auth = inject(AuthService);
  private readonly fb = inject(FormBuilder);
  private readonly destroyRef = inject(DestroyRef);

  readonly statuses = CAMPAIGN_STATUSES;
  readonly regions = REGIONS;
  readonly user = this.auth.user;
  readonly canRequest = this.auth.hasRole('REQUESTER') || this.auth.hasRole('ADMIN');

  readonly templates = signal<FormTemplate[]>([]);
  readonly summary = signal<DashboardSummary | null>(null);
  readonly page = signal<Page<CampaignSummary> | null>(null);
  readonly loading = signal(true);
  readonly error = signal<string | null>(null);

  readonly filters = this.fb.nonNullable.group({
    q: '',
    status: '' as CampaignStatus | '',
    type: '',
    region: '' as Region | '',
    mine: false,
  });

  private readonly pageIndex$ = new BehaviorSubject(0);
  readonly sort = signal<SortState>({ sort: 'updatedAt', dir: 'desc' });
  private readonly sort$ = new BehaviorSubject<SortState>(this.sort());

  constructor() {
    this.admin.listTemplates().subscribe({ next: (t) => this.templates.set(t), error: () => this.templates.set([]) });
    this.campaigns.dashboard().subscribe({ next: (s) => this.summary.set(s), error: () => this.summary.set(null) });

    const filter$ = this.filters.valueChanges.pipe(
      startWith(this.filters.getRawValue()),
      map(() => this.filters.getRawValue()),
      debounceTime(250),
      distinctUntilChanged((a, b) => JSON.stringify(a) === JSON.stringify(b)),
      tap(() => this.pageIndex$.next(0)),
    );

    combineLatest([filter$, this.pageIndex$.pipe(distinctUntilChanged()), this.sort$])
      .pipe(
        debounceTime(0),
        tap(() => {
          this.loading.set(true);
          this.error.set(null);
        }),
        switchMap(([f, pageIndex, sort]) =>
          this.campaigns.search(this.toFilter(f, pageIndex, sort)).pipe(
            catchError((err) => {
              this.error.set(toApiError(err).message);
              return of(null);
            }),
          ),
        ),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((page) => {
        this.loading.set(false);
        if (page) this.page.set(page);
      });
  }

  filterByStatus(status: CampaignStatus | ''): void {
    this.filters.patchValue({ status });
  }

  clearFilters(): void {
    this.filters.reset();
  }

  sortBy(column: string): void {
    const current = this.sort();
    const next: SortState =
      current.sort === column ? { sort: column, dir: current.dir === 'asc' ? 'desc' : 'asc' } : { sort: column, dir: 'asc' };
    this.sort.set(next);
    this.sort$.next(next);
  }

  sortIndicator(column: string): string {
    const s = this.sort();
    return s.sort === column ? (s.dir === 'asc' ? '▲' : '▼') : '';
  }

  goTo(pageIndex: number): void {
    this.pageIndex$.next(pageIndex);
  }

  count(status: CampaignStatus): number {
    return this.summary()?.byStatus[status] ?? 0;
  }

  private toFilter(f: FilterValue, page: number, sort: SortState): CampaignFilter {
    return {
      q: f.q,
      status: f.status ? [f.status] : [],
      type: f.type || undefined,
      region: f.region || undefined,
      owner: f.mine ? this.user()?.username : undefined,
      page,
      size: PAGE_SIZE,
      sort: sort.sort,
      dir: sort.dir,
    };
  }
}
