"""2.0 local composition pilot. Does not send any image or simulate a provider."""
import json
import sys
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageOps
from build import FULL, Lab, snapshot, photo, crop, run, retained, csv_save


def render(out):
    out.mkdir(exist_ok=True, parents=True)
    _, test = snapshot()
    votes = Lab('benchmark')
    rows = []
    font = ImageFont.truetype('DejaVuSans.ttf', 20)
    for page in range(4):
        canvas = Image.new('RGB', (1580, 1730), '#101214')
        draw = ImageDraw.Draw(canvas)
        for j, title in enumerate(['A   Asli', 'D   Konteks lama', 'G   Lokal 2.0', 'Online']):
            draw.text((20 + 390*j, 20), title, '#ffd337', font)
        for k, row in enumerate(test[6*page:6*page+6]):
            sid = row['id']
            y = 70 + k*276
            draw.text((20,y), f"{sid}    /    {row['category']}", '#e5ece7', font)
            img = photo(row)
            old = run(row, '--improved')['proposals']
            local = run(row, '--compose', '3.5')
            views = local['views']
            assert 6 <= len(views) <= 10 and FULL in views
            assert len(set(tuple(r) for r in views)) == len(views)
            for x,t,r,b in views:
                assert 0 <= x < r <= 1 and 0 <= t < b <= 1
                assert r-x >= 1/3.5-1e-6 and abs((r-x)-(b-t))<1e-6
            rects = [FULL,old[0]['rect'] if old else FULL,views[0]]
            for j, (method, rect) in enumerate(zip('ADG',rects)):
                tile = ImageOps.pad(crop(img,rect),(371,222),color='#060707')
                canvas.paste(tile, (20+390*j,y+32))
                if j<2:
                    votes.pair(row,img,[method,'G'],[rect,views[0]])
                rows.append(dict(scene=sid,category=row['category'],method=method,
                                 status='KEEP' if rect==FULL else 'SELECT',
                                 zoom=1/(rect[2]-rect[0]),roi_retained=retained(np.array(rect),row['subject']),
                                 compute_us=local['compute_us'] if j==2 else None,
                                 rect=rect,views=json.dumps(views) if j==2 else None,
                                 source=row['foreign_landing_url']))
            draw.text((1190,y+130), 'Belum diuji', '#98a5a0', font)
        canvas.save(out/f'pilot-{page+1}.jpg', quality=95)
    csv_save(out/'pilot.csv',rows)
    votes.save(out/'blind')
    for m in 'ADG':
        sub = [r for r in rows if r['method']==m]
        print(m,'KEEP',sum(r['status']=='KEEP' for r in sub),
              'ROI',np.mean([r['roi_retained'] for r in sub]),
              'max zoom',max(r['zoom'] for r in sub))
    print('host compute p95 us', np.percentile([r['compute_us'] for r in rows if r['method']=='G'],95))


if __name__=='__main__':
    render(Path(sys.argv[1]))
