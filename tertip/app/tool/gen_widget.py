import os
import pathlib
RES = str(pathlib.Path(__file__).resolve().parent / 'android/app/src/main/res')
N = 6
A = 'xmlns:android="http://schemas.android.com/apk/res/android"'
SAMPLE = [("📚", "Reading book", "12:40 / 01:00:00"), ("💧", "Drink water", "3/8 glasses"), ("💪", "Morning workout", "Completed")]

def vis(i): return 'visible' if i < len(SAMPLE) else 'gone'
def sample(i, k): return SAMPLE[i][k] if i < len(SAMPLE) else ''

def tv(id_, size, color='#FFFFFFFF', bold=False, extra='', text='', family='sans-serif'):
    fam = 'sans-serif-medium' if bold else family
    return f'''<TextView android:id="@+id/{id_}" android:layout_width="wrap_content" android:layout_height="wrap_content"
    android:textSize="{size}sp" android:textColor="{color}" android:fontFamily="{fam}" android:maxLines="1" android:ellipsize="end"
    android:text="{text}" {extra}/>'''

def header_tertip():
    return f'''
    <LinearLayout android:id="@+id/header" android:layout_width="match_parent" android:layout_height="wrap_content" android:orientation="vertical">
      <LinearLayout android:layout_width="match_parent" android:layout_height="wrap_content" android:gravity="center_vertical" android:orientation="horizontal">
        <ImageView android:id="@+id/h_icon" android:layout_width="20dp" android:layout_height="20dp" android:src="@drawable/tw_flame" />
        <LinearLayout android:layout_width="0dp" android:layout_weight="1" android:layout_height="wrap_content" android:layout_marginStart="8dp" android:orientation="vertical">
          {tv('h_title', 15, bold=True, text='Today')}
          {tv('h_date', 11, '#FF8B94A3', text='Wed, 2 Dec')}
        </LinearLayout>
        {tv('h_count', 24, '#FFFF8652', family='sans-serif-black', text='2/3')}
        <ImageView android:id="@+id/h_gear" android:layout_width="34dp" android:layout_height="34dp" android:layout_marginStart="6dp" android:padding="8dp" android:src="@drawable/tw_gear" />
      </LinearLayout>
      <ImageView android:id="@+id/h_prog" android:layout_width="match_parent" android:layout_height="6dp" android:layout_marginTop="8dp" android:layout_marginBottom="10dp" android:scaleType="fitXY" android:src="@drawable/tw_prog_placeholder" />
    </LinearLayout>'''

def header_samsung():
    return f'''
    <LinearLayout android:id="@+id/header" android:layout_width="match_parent" android:layout_height="wrap_content" android:gravity="center_vertical" android:paddingBottom="8dp" android:orientation="horizontal">
      <ImageView android:id="@+id/h_icon" android:layout_width="0dp" android:layout_height="0dp" android:visibility="gone" />
      <LinearLayout android:layout_width="0dp" android:layout_weight="1" android:layout_height="wrap_content" android:orientation="vertical">
        {tv('h_title', 18, '#FF000000', bold=True, text='Today')}
        {tv('h_date', 12, '#FF8E8E93', text='2 of 3 done')}
      </LinearLayout>
      {tv('h_count', 13, '#FF3E91FF', bold=True, text='2/3', extra='android:paddingStart="10dp" android:paddingEnd="10dp" android:paddingTop="3dp" android:paddingBottom="3dp" android:background="@drawable/tw_badge"')}
      <ImageView android:id="@+id/h_prog" android:layout_width="0dp" android:layout_height="0dp" android:visibility="gone" />
      <ImageView android:id="@+id/h_gear" android:layout_width="34dp" android:layout_height="34dp" android:layout_marginStart="4dp" android:padding="8dp" android:src="@drawable/tw_more" />
    </LinearLayout>'''

def header_xiaomi():
    return f'''
    <LinearLayout android:id="@+id/header" android:layout_width="match_parent" android:layout_height="wrap_content" android:gravity="center_vertical" android:paddingBottom="10dp" android:orientation="horizontal">
      <LinearLayout android:layout_width="0dp" android:layout_weight="1" android:layout_height="wrap_content" android:orientation="vertical">
        {tv('h_count', 30, '#FF000000', text='2/3', family='sans-serif-black', extra='android:includeFontPadding="false"')}
        {tv('h_title', 13, '#FF000000', bold=True, text='Today')}
        {tv('h_date', 11, '#FF8E8E93', text='Wed, 2 Dec')}
      </LinearLayout>
      <FrameLayout android:layout_width="58dp" android:layout_height="58dp">
        <ImageView android:id="@+id/h_prog" android:layout_width="match_parent" android:layout_height="match_parent" android:src="@drawable/tw_prog_placeholder" />
        <ImageView android:id="@+id/h_icon" android:layout_width="22dp" android:layout_height="22dp" android:layout_gravity="center" android:src="@drawable/tw_flame" />
      </FrameLayout>
      <ImageView android:id="@+id/h_gear" android:layout_width="30dp" android:layout_height="30dp" android:layout_gravity="top" android:layout_marginStart="2dp" android:padding="7dp" android:src="@drawable/tw_gear" />
    </LinearLayout>'''

def avatar(i, size):
    return f'''<FrameLayout android:layout_width="{size}dp" android:layout_height="{size}dp">
          <ImageView android:id="@+id/r{i}_dot" android:layout_width="match_parent" android:layout_height="match_parent" android:src="@drawable/tw_circle" />
          <TextView android:id="@+id/r{i}_av" android:layout_width="match_parent" android:layout_height="match_parent" android:gravity="center"
              android:textSize="{int(size*0.45)}sp" android:textColor="#FF05080C" android:fontFamily="sans-serif-black" android:text="{sample(i,0)}" />
        </FrameLayout>'''

def action(i, size, pad):
    return f'''<FrameLayout android:id="@+id/r{i}_btn" android:layout_width="{size+12}dp" android:layout_height="{size+12}dp" android:padding="6dp">
          <ImageView android:id="@+id/r{i}_act_bg" android:layout_width="match_parent" android:layout_height="match_parent" android:src="@drawable/tw_ring" />
          <ImageView android:id="@+id/r{i}_act" android:layout_width="match_parent" android:layout_height="match_parent" android:padding="{pad}dp" android:src="@drawable/tw_check" />
        </FrameLayout>'''

def texts(i, tsize, ssize, tcolor, scolor):
    return f'''<LinearLayout android:layout_width="0dp" android:layout_weight="1" android:layout_height="wrap_content" android:layout_marginStart="10dp" android:orientation="vertical">
          {tv(f'r{i}_title', tsize, tcolor, bold=True, text=sample(i,1))}
          <FrameLayout android:layout_width="wrap_content" android:layout_height="wrap_content">
            {tv(f'r{i}_sub', ssize, scolor, text=sample(i,2))}
            <Chronometer android:id="@+id/r{i}_chrono" android:layout_width="wrap_content" android:layout_height="wrap_content" android:visibility="gone"
                android:textSize="{ssize}sp" android:textColor="{scolor}" android:fontFamily="sans-serif-medium" />
          </FrameLayout>
        </LinearLayout>'''

def row_tertip(i):
    return f'''
    <FrameLayout android:id="@+id/r{i}" android:layout_width="match_parent" android:layout_height="52dp" android:layout_marginBottom="6dp" android:visibility="{vis(i)}">
      <ImageView android:id="@+id/r{i}_bg" android:layout_width="match_parent" android:layout_height="match_parent" android:scaleType="fitXY" android:src="@drawable/tw_pill" />
      <LinearLayout android:id="@+id/r{i}_body" android:layout_width="match_parent" android:layout_height="match_parent" android:gravity="center_vertical" android:paddingStart="7dp" android:paddingEnd="4dp" android:orientation="horizontal">
        {avatar(i, 38)}
        {texts(i, 14, 12, '#FFE9ECF2', '#FF8B94A3')}
        {action(i, 30, 6)}
      </LinearLayout>
    </FrameLayout>'''

def row_samsung(i):
    return f'''
    <FrameLayout android:id="@+id/r{i}" android:layout_width="match_parent" android:layout_height="46dp" android:visibility="{vis(i)}">
      <ImageView android:id="@+id/r{i}_bg" android:layout_width="0dp" android:layout_height="0dp" android:visibility="gone" />
      <LinearLayout android:id="@+id/r{i}_body" android:layout_width="match_parent" android:layout_height="match_parent" android:gravity="center_vertical" android:orientation="horizontal">
        {action(i, 24, 5)}
        <LinearLayout android:layout_width="0dp" android:layout_weight="1" android:layout_height="wrap_content" android:layout_marginStart="6dp" android:orientation="vertical">
          {tv(f'r{i}_title', 15, '#FF000000', text=sample(i,1))}
          <FrameLayout android:layout_width="wrap_content" android:layout_height="wrap_content">
            {tv(f'r{i}_sub', 12, '#FF8E8E93', text=sample(i,2))}
            <Chronometer android:id="@+id/r{i}_chrono" android:layout_width="wrap_content" android:layout_height="wrap_content" android:visibility="gone"
                android:textSize="12sp" android:textColor="#FF8E8E93" />
          </FrameLayout>
        </LinearLayout>
        <FrameLayout android:layout_width="26dp" android:layout_height="26dp" android:layout_marginStart="6dp">
          <ImageView android:id="@+id/r{i}_dot" android:layout_width="match_parent" android:layout_height="match_parent" android:src="@drawable/tw_circle" />
          <TextView android:id="@+id/r{i}_av" android:layout_width="match_parent" android:layout_height="match_parent" android:gravity="center" android:textSize="13sp" android:text="{sample(i,0)}" />
        </FrameLayout>
      </LinearLayout>
    </FrameLayout>'''

def row_xiaomi(i):
    return f'''
    <FrameLayout android:id="@+id/r{i}" android:layout_width="match_parent" android:layout_height="50dp" android:layout_marginBottom="6dp" android:visibility="{vis(i)}">
      <ImageView android:id="@+id/r{i}_bg" android:layout_width="match_parent" android:layout_height="match_parent" android:scaleType="fitXY" android:src="@drawable/tw_card" />
      <LinearLayout android:id="@+id/r{i}_body" android:layout_width="match_parent" android:layout_height="match_parent" android:gravity="center_vertical" android:paddingStart="12dp" android:paddingEnd="4dp" android:orientation="horizontal">
        <FrameLayout android:layout_width="30dp" android:layout_height="30dp">
          <ImageView android:id="@+id/r{i}_dot" android:layout_width="match_parent" android:layout_height="match_parent" android:src="@drawable/tw_squircle" />
          <TextView android:id="@+id/r{i}_av" android:layout_width="match_parent" android:layout_height="match_parent" android:gravity="center" android:textSize="15sp" android:textColor="#FFFFFFFF" android:fontFamily="sans-serif-black" android:text="{sample(i,0)}" />
        </FrameLayout>
        {texts(i, 14, 11, '#FF000000', '#FF8E8E93')}
        {action(i, 28, 6)}
      </LinearLayout>
    </FrameLayout>'''

def layout(name, header, row, pad, radius_drawable):
    rows = ''.join(row(i) for i in range(N))
    xml = f'''<?xml version="1.0" encoding="utf-8"?>
<!-- GENERATED by gen_widget.py -->
<FrameLayout {A} android:id="@+id/root" android:layout_width="match_parent" android:layout_height="match_parent">
  <ImageView android:id="@+id/bg" android:layout_width="match_parent" android:layout_height="match_parent" android:scaleType="fitXY" android:src="@drawable/{radius_drawable}" />
  <LinearLayout android:layout_width="match_parent" android:layout_height="match_parent" android:orientation="vertical" android:padding="{pad}dp">
    {header()}
    <LinearLayout android:id="@+id/rows" android:layout_width="match_parent" android:layout_height="wrap_content" android:orientation="vertical">{rows}
    </LinearLayout>
    <TextView android:id="@+id/empty" android:layout_width="match_parent" android:layout_height="0dp" android:layout_weight="1" android:gravity="center"
        android:textSize="14sp" android:textColor="#FF8B94A3" android:fontFamily="sans-serif-medium" android:visibility="gone" android:text="" />
    <TextView android:id="@+id/more" android:layout_width="match_parent" android:layout_height="wrap_content" android:gravity="center"
        android:textSize="12sp" android:textColor="#FF8B94A3" android:fontFamily="sans-serif-medium" android:visibility="gone" android:text="" />
  </LinearLayout>
</FrameLayout>
'''
    open(os.path.join(RES, 'layout', name + '.xml'), 'w').write(xml)

os.makedirs(os.path.join(RES, 'layout'), exist_ok=True)
layout('tw_tertip', header_tertip, row_tertip, 14, 'tw_bg_28')
layout('tw_samsung', header_samsung, row_samsung, 18, 'tw_bg_26')
layout('tw_xiaomi', header_xiaomi, row_xiaomi, 14, 'tw_bg_24')

D = os.path.join(RES, 'drawable'); os.makedirs(D, exist_ok=True)
def shape(name, body):
    open(os.path.join(D, name + '.xml'), 'w').write(f'<?xml version="1.0" encoding="utf-8"?>\n{body}\n')
for r in (24, 26, 28):
    shape(f'tw_bg_{r}', f'<shape {A} android:shape="rectangle"><solid android:color="#FFFFFFFF"/><corners android:radius="{r}dp"/></shape>')
shape('tw_pill', f'<shape {A} android:shape="rectangle"><solid android:color="#FFFFFFFF"/><corners android:radius="26dp"/></shape>')
shape('tw_card', f'<shape {A} android:shape="rectangle"><solid android:color="#FFFFFFFF"/><corners android:radius="16dp"/></shape>')
shape('tw_squircle', f'<shape {A} android:shape="rectangle"><solid android:color="#FFFFFFFF"/><corners android:radius="10dp"/></shape>')
shape('tw_circle', f'<shape {A} android:shape="oval"><solid android:color="#FFFFFFFF"/></shape>')
vec_ring = True
shape('tw_badge', f'<shape {A} android:shape="rectangle"><solid android:color="#1F3E91FF"/><corners android:radius="12dp"/></shape>')
shape('tw_prog_placeholder', f'<shape {A} android:shape="rectangle"><solid android:color="#33FF8652"/><corners android:radius="3dp"/></shape>')

def vec(name, path, vb=24, fill=True, stroke=0):
    p = f'android:fillColor="#FFFFFFFF"' if fill else f'android:strokeColor="#FFFFFFFF" android:strokeWidth="{stroke}" android:strokeLineCap="round" android:strokeLineJoin="round" android:fillColor="#00000000"'
    shape(name, f'<vector {A} android:width="24dp" android:height="24dp" android:viewportWidth="{vb}" android:viewportHeight="{vb}"><path {p} android:pathData="{path}"/></vector>')
vec('tw_check', 'M5,12.5 L10,17.5 L19,7', fill=False, stroke=2.8)
vec('tw_plus', 'M12,5 L12,19 M5,12 L19,12', fill=False, stroke=2.8)
vec('tw_close', 'M6,6 L18,18 M18,6 L6,18', fill=False, stroke=2.8)
vec('tw_play', 'M8,5.5 L8,18.5 L18.5,12 Z')
vec('tw_pause', 'M7,5h3.5v14h-3.5z M13.5,5h3.5v14h-3.5z')
vec('tw_skip', 'M5,6 L12,12 L5,18 Z M12,6 L19,12 L12,18 Z')
vec('tw_flame', 'M13.5,0.67s0.74,2.65 0.74,4.8c0,2.06 -1.35,3.73 -3.41,3.73 -2.07,0 -3.63,-1.67 -3.63,-3.73l0.03,-0.36C5.21,7.51 4,10.62 4,14c0,4.42 3.58,8 8,8s8,-3.58 8,-8C20,8.61 17.41,3.8 13.5,0.67zM11.71,19c-1.78,0 -3.22,-1.4 -3.22,-3.14 0,-1.62 1.05,-2.76 2.81,-3.12 1.77,-0.36 3.6,-1.21 4.62,-2.58 0.39,1.29 0.59,2.65 0.59,4.04 0,2.65 -2.15,4.8 -4.8,4.8z')
vec('tw_gear', 'M19.14,12.94c0.04,-0.3 0.06,-0.61 0.06,-0.94c0,-0.32 -0.02,-0.64 -0.07,-0.94l2.03,-1.58c0.18,-0.14 0.23,-0.41 0.12,-0.61l-1.92,-3.32c-0.12,-0.22 -0.37,-0.29 -0.59,-0.22l-2.39,0.96c-0.5,-0.38 -1.03,-0.7 -1.62,-0.94L14.4,2.81c-0.04,-0.24 -0.24,-0.41 -0.48,-0.41h-3.84c-0.24,0 -0.43,0.17 -0.47,0.41L9.25,5.35C8.66,5.59 8.12,5.92 7.63,6.29L5.24,5.33c-0.22,-0.08 -0.47,0 -0.59,0.22L2.74,8.87C2.62,9.08 2.66,9.34 2.86,9.48l2.03,1.58C4.84,11.36 4.8,11.69 4.8,12s0.02,0.64 0.07,0.94l-2.03,1.58c-0.18,0.14 -0.23,0.41 -0.12,0.61l1.92,3.32c0.12,0.22 0.37,0.29 0.59,0.22l2.39,-0.96c0.5,0.38 1.03,0.7 1.62,0.94l0.36,2.54c0.05,0.24 0.24,0.41 0.48,0.41h3.84c0.24,0 0.44,-0.17 0.47,-0.41l0.36,-2.54c0.59,-0.24 1.13,-0.56 1.62,-0.94l2.39,0.96c0.22,0.08 0.47,0 0.59,-0.22l1.92,-3.32c0.12,-0.22 0.07,-0.47 -0.12,-0.61L19.14,12.94zM12,15.6c-1.98,0 -3.6,-1.62 -3.6,-3.6s1.62,-3.6 3.6,-3.6s3.6,1.62 3.6,3.6S13.98,15.6 12,15.6z')
vec('tw_more', 'M12,8c1.1,0 2,-0.9 2,-2s-0.9,-2 -2,-2 -2,0.9 -2,2 0.9,2 2,2zM12,10c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2zM12,16c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2z')
shape('tw_ring', f'<vector {A} android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24"><path android:strokeColor="#FFFFFFFF" android:strokeWidth="2" android:fillColor="#00000000" android:pathData="M12,1.6a10.4,10.4 0 1,0 0.001,0z"/></vector>')
print('ok')
