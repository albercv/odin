/** «1 documento», «3 documentos». */
export const noun = (n: number, one: string, many: string) => `${n} ${n === 1 ? one : many}`;
