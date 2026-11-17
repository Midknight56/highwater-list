// Model answers often come as Markdown. The test answer on S20 is shown as plain words.
export function plainAnswer(text: string): string {
  return text
    .split('\n')
    .map((line) => line
      .replace(/^\s{0,3}#{1,6}\s+/, '')
      .replace(/^(\s*)[*-]\s+/, '$1• ')
      .replace(/\*\*([^*]+)\*\*/g, '$1')
      .replace(/__([^_]+)__/g, '$1')
      .replace(/(^|[^*\w])\*([^*\s][^*]*)\*(?!\*)/g, '$1$2')
      .replace(/`([^`]+)`/g, '$1'))
    .join('\n')
    .trim();
}
