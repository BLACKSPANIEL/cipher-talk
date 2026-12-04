export type LegalBlock =
  | { type: 'p'; text: string }
  | { type: 'h3'; text: string }
  | { type: 'list'; items: string[]; ordered?: boolean }
  | { type: 'table'; headers: string[]; rows: string[][] }
  | { type: 'callout'; title?: string; text: string; tone?: 'info' | 'warning' }
  | { type: 'code'; text: string }
  | { type: 'definitions'; items: { term: string; text: string }[] };

export interface LegalSection {
  id: string;
  title: string;
  blocks: LegalBlock[];
}

export interface LegalDoc {
  slug: string;
  title: string;
  shortTitle: string;
  description: string;
  category: 'core' | 'data' | 'security' | 'legal';
  updated: string;
  version: string;
  sections: LegalSection[];
  related?: string[];
}
