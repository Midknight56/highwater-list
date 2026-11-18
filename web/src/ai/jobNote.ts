import type { Job } from '../../kit/types';
import { t } from '../ui/parts';

/** R10: the words for a job held after a lapsed run. It may have reached the cloud, so it waits for Try now. */
export function jobNote(j: Pick<Job, 'status' | 'uncertain'>): string | null {
  return j.status === 'failed' && j.uncertain === true ? t('job.uncertain') : null;
}
