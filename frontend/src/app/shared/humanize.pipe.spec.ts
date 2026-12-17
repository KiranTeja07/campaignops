import { HumanizePipe } from './humanize.pipe';

describe('HumanizePipe', () => {
  const pipe = new HumanizePipe();

  it('turns enum constants into sentence case', () => {
    expect(pipe.transform('IN_PROGRESS')).toBe('In progress');
    expect(pipe.transform('SOCIAL_MEDIA')).toBe('Social media');
    expect(pipe.transform('DRAFT')).toBe('Draft');
  });

  it('handles empty values', () => {
    expect(pipe.transform(null)).toBe('');
    expect(pipe.transform(undefined)).toBe('');
    expect(pipe.transform('')).toBe('');
  });
});
