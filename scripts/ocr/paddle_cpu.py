# Same box detection, CTC decoding and row grouping as the 0.73 desktop experiment.
import math
import cv2
import numpy as np
import onnxruntime as ort
import pyclipper
import yaml


def load(directory, language):
    options = ort.SessionOptions()
    options.intra_op_num_threads = 3
    options.log_severity_level = 3
    def session(name):
        return ort.InferenceSession(str(directory / (name + '.onnx')), options, providers=['CPUExecutionProvider'])
    detector = session('PP-OCRv5_mobile_det_onnx')
    name = language + '_PP-OCRv5_mobile_rec_onnx'
    reader = session(name)
    metadata = yaml.safe_load((directory / (name + '.yml')).read_text(encoding='utf8'))
    chars = [''] + list(map(str, metadata['PostProcess']['character_dict'])) + [' ']
    if len(chars) != reader.get_outputs()[0].shape[-1]:
        raise ValueError('Model dictionary length mismatch')
    return lambda image: layout(recognize(detect(image, detector), reader, chars))


def run(m, x):
    return m.run(None, {m.get_inputs()[0].name: x.astype(np.float32)})[0]


def detect(im, det):
    h, w = im.shape[:2]
    ratio = 960 / max(w, h)
    a, b = [max(32, round(z * ratio / 32) * 32) for z in [w, h]]
    x = cv2.resize(im, (a, b))
    x = (x / 255.0 - [0.485, 0.456, 0.406]) / [0.229, 0.224, 0.225]
    conf = run(det, x.transpose(2, 0, 1)[None])[0, 0]
    contours = cv2.findContours((conf > 0.3).astype('uint8'), cv2.RETR_LIST, cv2.CHAIN_APPROX_SIMPLE)[0]
    out = []
    for c in contours[:1000]:
        box = cv2.minAreaRect(c)
        if min(box[1]) < 3:
            continue
        corners = cv2.boxPoints(box)
        x0, y0, ww, hh = cv2.boundingRect(corners)
        x1, y1 = (min(a, x0 + ww), min(b, y0 + hh))
        x0, y0 = (max(0, x0), max(0, y0))
        mask = np.zeros((y1 - y0, x1 - x0), np.uint8)
        cv2.fillPoly(mask, [(corners - [x0, y0]).astype(np.int32)], 1)
        if cv2.mean(conf[y0:y1, x0:x1], mask)[0] < 0.6:
            continue
        p = pyclipper.PyclipperOffset()
        p.AddPath(corners.astype(np.int32).tolist(), pyclipper.JT_ROUND, pyclipper.ET_CLOSEDPOLYGON)
        u = p.Execute(cv2.contourArea(corners) * 1.5 / cv2.arcLength(corners, True))
        if len(u) != 1:
            continue
        pts = cv2.boxPoints(cv2.minAreaRect(np.array(u[0], np.float32)))
        pts = pts * np.array([w / a, h / b])
        pts = pts[pts[:, 0].argsort()]
        tl, bl = sorted(pts[:2], key=lambda t: t[1])
        tr, br = sorted(pts[2:], key=lambda t: t[1])
        cw = round(np.linalg.norm(tl - tr))
        ch = round(np.linalg.norm(tl - bl))
        if min(cw, ch) < 4:
            continue
        M = cv2.getPerspectiveTransform(np.float32([tl, tr, br, bl]), np.float32([[0, 0], [cw, 0], [cw, ch], [0, ch]]))
        crop = cv2.warpPerspective(im, M, (cw, ch), flags=cv2.INTER_CUBIC, borderMode=cv2.BORDER_REPLICATE)
        if ch >= cw * 1.5:
            crop = np.rot90(crop)
        out.append(([round(t) for t in (pts[:, 0].mean(), pts[:, 1].mean(), cw, ch)], crop))
    return sorted(out, key=lambda item: item[0][1])


def recognize(boxes, m, chars):
    order = sorted(range(len(boxes)), key=lambda i: boxes[i][1].shape[1] / boxes[i][1].shape[0])
    lines = []
    for start in range(0, len(order), 8):
        group = [boxes[i] for i in order[start:start + 8]]
        widths = [min(2400, math.ceil(48 * pic.shape[1] / pic.shape[0])) for _, pic in group]
        x = np.zeros((len(group), 3, 48, max(320, max(widths))), np.float32)
        for j, ((_, pic), w) in enumerate(zip(group, widths)):
            x[j, :, :, :w] = cv2.resize(pic, (w, 48)).transpose(2, 0, 1) / 127.5 - 1.0
        probs = run(m, x)
        for (rect, _), logits in zip(group, probs):
            ids = logits.argmax(-1)
            ok = (ids != 0) & (ids != np.r_[-1, ids[:-1]])
            text = ''.join((chars[i] for i in ids[ok])).strip()
            if text:
                lines.append(rect + [round(float(logits[ok].max(-1).mean()), 3), text])
    return sorted(lines, key=lambda l: l[1])


def layout(lines):
    rows = []
    for l in lines:
        if l[4] < 0.5:
            continue
        if not rows or abs(l[1] - rows[-1][0][1]) > 0.42 * min(l[3], rows[-1][0][3]):
            rows.append([])
        rows[-1].append(l)
    return '\n'.join((' '.join((t[-1] for t in sorted(r))) for r in rows))
