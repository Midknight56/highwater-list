// The line shown in place of the app when start up fails. A saved list that could not be read gets the shared
// err.load sentence (the same on all 3 apps); any other failure gets null, and main.tsx keeps its browser line.
import strings from '@shared/tables/strings.en.json';
import { LoadError } from '../data/repo';

export function startMessage(e: unknown): string | null {
  if (e instanceof LoadError) return (strings as Record<string, string>)['err.load']!;
  return null;
}
