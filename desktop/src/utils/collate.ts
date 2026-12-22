const collator = new Intl.Collator(undefined, { sensitivity: "base" });

export const compareText: (a: string, b: string) => number = collator.compare;
