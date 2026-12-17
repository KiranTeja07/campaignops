import { Pipe, PipeTransform } from '@angular/core';

/** IN_PROGRESS -> "In progress", SOCIAL_MEDIA -> "Social media". */
@Pipe({ name: 'humanize' })
export class HumanizePipe implements PipeTransform {
  transform(value: string | null | undefined): string {
    if (!value) return '';
    const words = value.toLowerCase().split('_').join(' ');
    return words.charAt(0).toUpperCase() + words.slice(1);
  }
}
