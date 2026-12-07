import { Popover, PopoverContent, PopoverTrigger } from '@radix-ui/react-popover';
import { useState, type FormEvent } from 'react';
import { MAX_DELAY_MS, readApiDelayMs, saveApiDelayMs } from './api-delay';

export function MockSettings() {
    const [open, setOpen] = useState(false);
    const [saveFailed, setSaveFailed] = useState(false);

    function applyDelay(event: FormEvent<HTMLFormElement>) {
        event.preventDefault();
        const ms = Number(new FormData(event.currentTarget).get('delayMs'));
        try {
            saveApiDelayMs(ms);
            setOpen(false);
        } catch {
            setSaveFailed(true);
        }
    }

    return (
        <div className="position-fixed bottom-0 end-0 m-3 z-3">
            <Popover open={open} onOpenChange={nextOpen => {
                setOpen(nextOpen);
                setSaveFailed(false);
            }}>
                <PopoverTrigger asChild>
                    <button type="button" className="btn btn-sm btn-light border shadow-sm">Настройки мока</button>
                </PopoverTrigger>
                <PopoverContent side="top" align="end" sideOffset={8} collisionPadding={8}
                                aria-label="Настройки мока" className="bg-body border rounded shadow-sm p-3">
                    <form onSubmit={applyDelay}>
                        <label className="form-label" htmlFor="mock-api-delay">Задержка API, мс</label>
                        <div className="input-group input-group-sm">
                            <input id="mock-api-delay" name="delayMs" type="number" className="form-control"
                                   min={0} max={MAX_DELAY_MS} step={1} required defaultValue={readApiDelayMs()} />
                            <button className="btn btn-primary" type="submit">Применить</button>
                        </div>
                        {saveFailed && <div className="text-danger small mt-2" role="alert">Не удалось сохранить настройку в браузере.</div>}
                    </form>
                </PopoverContent>
            </Popover>
        </div>
    );
}
