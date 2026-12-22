import * as io from 'io-ts'

export const TLanguage = io.keyof({
    EN: null,
    RU: null,
});
export type Language = io.TypeOf<typeof TLanguage>;
