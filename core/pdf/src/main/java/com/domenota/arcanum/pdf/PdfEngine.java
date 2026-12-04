package com.domenota.arcanum.pdf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.ParcelFileDescriptor;
import io.legere.pdfiumandroid.FindFlags;
import io.legere.pdfiumandroid.FindResult;
import io.legere.pdfiumandroid.LoggerInterface;
import io.legere.pdfiumandroid.PdfDocument;
import io.legere.pdfiumandroid.PdfPage;
import io.legere.pdfiumandroid.PdfTextPage;
import io.legere.pdfiumandroid.PdfiumCore;
import io.legere.pdfiumandroid.PdfPasswordException;
import io.legere.pdfiumandroid.util.Config;
import io.legere.pdfiumandroid.util.AlreadyClosedBehavior;
import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Read-only native engine. The Kotlin-facing ABI contains only Android/Java types.
 * Call from a bounded IO dispatcher; never opens a URL, byte[] document or write API. */
public final class PdfEngine implements Closeable {
    private PdfDocument document;
    public static final class PasswordRequiredException extends IOException {
        public PasswordRequiredException() { super("PDF_PASSWORD_REQUIRED"); }
    }
    public PdfEngine(Context context, File ownedFile, String password) throws IOException {
        ParcelFileDescriptor fd=ParcelFileDescriptor.open(ownedFile,ParcelFileDescriptor.MODE_READ_ONLY);
        try {
            LoggerInterface silent=new LoggerInterface() {
                @Override public void d(String tag,String message) {}
                @Override public void e(String tag,Throwable error,String message) {}
            };
            document=new PdfiumCore(context,new Config(silent,AlreadyClosedBehavior.EXCEPTION)).newDocument(fd,password);
        } catch(PdfPasswordException error) { fd.close();throw new PasswordRequiredException(); }
        catch(Throwable error) { fd.close();throw error; }
    }
    private PdfDocument doc() { if(document==null) throw new IllegalStateException("PDF_CLOSED");return document; }
    private void pageIndex(int page) {if(page<0 || page>=doc().getPageCount())throw new IllegalArgumentException("PDF_PAGE");}
    public synchronized int pageCount() {return doc().getPageCount();}
    public static final class PageSize {
        public final int width,height;
        public PageSize(int width,int height) {this.width=width;this.height=height;}
    }
    public synchronized PageSize pageSize(int index) {
        pageIndex(index);
        try(PdfPage page=doc().openPage(index)) {return new PageSize(Math.max(1,page.getPageWidthPoint()),Math.max(1,page.getPageHeightPoint()));}
    }
    public synchronized Bitmap render(int index,int maxSide,boolean night) {
        if(maxSide<64 || maxSide>3072)throw new IllegalArgumentException("PDF_RENDER_SIZE");
        pageIndex(index);
        try(PdfPage page=doc().openPage(index)) {
            int w=Math.max(1,page.getPageWidthPoint()),h=Math.max(1,page.getPageHeightPoint());
            double scale=(double)maxSide/Math.max(w,h);
            return renderPage(page,Math.max(1,(int)(w*scale)),Math.max(1,(int)(h*scale)),0,0,
                Math.max(1,(int)(w*scale)),Math.max(1,(int)(h*scale)),night);
        }
    }
    /** A viewport tile, never an enormous full-page bitmap during zoom. */
    public synchronized Bitmap renderTile(int index,int width,int height,int fullWidth,int fullHeight,int x,int y,boolean night) {
        pageIndex(index);
        if(width<1 || height<1 || width>3072 || height>3072 || fullWidth<1 || fullHeight<1 ||
            fullWidth>1_000_000 || fullHeight>1_000_000)throw new IllegalArgumentException("PDF_TILE_SIZE");
        try(PdfPage page=doc().openPage(index)) {return renderPage(page,width,height,-x,-y,fullWidth,fullHeight,night);}
    }
    private Bitmap renderPage(PdfPage page,int width,int height,int x,int y,int fullWidth,int fullHeight,boolean night) {
        Bitmap image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        try {
            image.eraseColor(Color.WHITE);
            page.renderPageBitmap(image,x,y,fullWidth,fullHeight,true,false,Color.WHITE,Color.WHITE);
            if(night) {
                Paint paint=new Paint();paint.setColorFilter(new ColorMatrixColorFilter(new ColorMatrix(new float[]{
                    -1,0,0,0,255,0,-1,0,0,255,0,0,-1,0,255,0,0,0,1,0})));
                new Canvas(image).drawBitmap(image,0,0,paint);
            }
            return image;
        } catch(Throwable error) {image.recycle();throw error;}
    }
    public synchronized int textLength(int index) {
        pageIndex(index);try(PdfPage page=doc().openPage(index);PdfTextPage text=page.openTextPage()) {return Math.max(0,text.textPageCountChars());}
    }
    public synchronized String textRange(int index,int start,int length) {
        pageIndex(index);if(start<0 || length<0 || length>65_536)throw new IllegalArgumentException("PDF_TEXT_RANGE");
        try(PdfPage page=doc().openPage(index);PdfTextPage text=page.openTextPage()) {
            int total=Math.max(0,text.textPageCountChars());if(start>=total)return "";
            String value=text.textPageGetText(start,Math.min(length,total-start));return value==null?"":value;
        }
    }
    /** Exact glyph rectangles from the same PDFium text handle used by search. */
    private static RectF normalized(PdfPage page,RectF box) {
        Rect mapped=page.mapRectToDevice(0,0,10000,10000,0,box);
        return new RectF(Math.min(mapped.left,mapped.right)/10000f,Math.min(mapped.top,mapped.bottom)/10000f,
            Math.max(mapped.left,mapped.right)/10000f,Math.max(mapped.top,mapped.bottom)/10000f);
    }
    private static boolean rangeContains(PdfPage page,PdfTextPage text,int start,int length,float x,float y) {
        int count=Math.max(0,text.textPageCountRects(start,length));
        // A block contains at most 128 characters; fail rather than guess if its geometry is invalid.
        if(count>512)throw new IllegalStateException("PDF_SELECTION_GEOMETRY");
        for(int i=0;i<count;i++) {
            RectF box=text.textPageGetRect(i);
            if(box==null)continue;
            RectF mapped=normalized(page,box);
            if(x>=mapped.left-.004f && x<=mapped.right+.004f && y>=mapped.top-.004f && y<=mapped.bottom+.004f)
                return true;
        }
        return false;
    }
    private static int findCharacter(PdfPage page,PdfTextPage text,int start,int length,float x,float y) {
        if(!rangeContains(page,text,start,length,x,y))return -1;
        if(length==1)return start;
        int left=length/2;
        int found=findCharacter(page,text,start,left,x,y);
        return found>=0?found:findCharacter(page,text,start+left,length-left,x,y);
    }
    /** Bounded hit testing using actual text rectangles, not OCR or pixel guesses.
     * Dense pages can still be read through the paginated text panel. */
    public synchronized int characterAt(int index,float x,float y) {
        pageIndex(index);
        if(!Float.isFinite(x)||!Float.isFinite(y)||x<0||x>1||y<0||y>1)return -1;
        try(PdfPage page=doc().openPage(index);PdfTextPage text=page.openTextPage()) {
            int total=Math.max(0,text.textPageCountChars());
            if(total>65536)throw new IllegalArgumentException("PDF_SELECTION_PAGE_TOO_LONG");
            for(int start=0;start<total;start+=128) {
                int found=findCharacter(page,text,start,Math.min(128,total-start),x,y);
                if(found>=0)return found;
            }
            return -1;
        }
    }
    public synchronized Match select(int index,int anchor,int end) {
        pageIndex(index);
        if(anchor<0||end<0)throw new IllegalArgumentException("PDF_SELECTION_RANGE");
        int first=Math.min(anchor,end);long lengthLong=(long)Math.max(anchor,end)-first+1;
        if(lengthLong>8192)throw new IllegalArgumentException("PDF_SELECTION_TOO_LONG");
        int length=(int)lengthLong;
        try(PdfPage page=doc().openPage(index);PdfTextPage text=page.openTextPage()) {
            if((long)first+length>text.textPageCountChars())throw new IllegalArgumentException("PDF_SELECTION_RANGE");
            int count=Math.max(0,text.textPageCountRects(first,length));
            if(count>2048)throw new IllegalArgumentException("PDF_SELECTION_TOO_COMPLEX");
            List<RectF> boxes=new ArrayList<>();
            for(int i=0;i<count;i++) {
                RectF box=text.textPageGetRect(i);
                if(box!=null)boxes.add(normalized(page,box));
            }
            String selected=text.textPageGetText(first,length);
            return new Match(index,first,length,selected==null?"":selected,boxes);
        }
    }
    public static final class Match {
        public final int page,start,length;
        public final String context;
        public final List<RectF> boxes;
        public Match(int page,int start,int length,String context,List<RectF> boxes) {
            this.page=page;this.start=start;this.length=length;this.context=context;this.boxes=boxes;
        }
    }
    public static final class SearchPage {
        public final List<Match> matches;
        public final int nextCharacter;
        public SearchPage(List<Match> matches,int nextCharacter) {this.matches=matches;this.nextCharacter=nextCharacter;}
    }
    /** Up to maxHits results; the caller carries the next-character cursor. */
    public synchronized SearchPage search(int index,String query,int start,int maxHits) {
        pageIndex(index);if(query==null || query.trim().isEmpty() || query.length()>200 || start<0 || maxHits<1 || maxHits>200)
            throw new IllegalArgumentException("PDF_SEARCH");
        try(PdfPage page=doc().openPage(index);PdfTextPage text=page.openTextPage()) {
            int total=Math.max(0,text.textPageCountChars());List<Match> result=new ArrayList<>();int next=-1;
            FindResult search=text.findStart(query,Collections.<FindFlags>emptySet(),start);
            if(search==null)return new SearchPage(result,-1);
            try(FindResult found=search) {
                while(result.size()<maxHits && found.findNext()) {
                    int position=found.getSchResultIndex(),length=found.getSchCount();
                    if(position<0 || length<1 || position>=total)break;
                    int first=Math.max(0,position-48);String snippet=text.textPageGetText(first,Math.min(160,total-first));
                    List<RectF> boxes=new ArrayList<>();int rectangles=Math.min(64,Math.max(0,text.textPageCountRects(position,length)));
                    for(int i=0;i<rectangles;i++) {
                        RectF box=text.textPageGetRect(i);if(box==null)continue;
                        Rect mapped=page.mapRectToDevice(0,0,10000,10000,0,box);
                        boxes.add(new RectF(Math.min(mapped.left,mapped.right)/10000f,Math.min(mapped.top,mapped.bottom)/10000f,
                            Math.max(mapped.left,mapped.right)/10000f,Math.max(mapped.top,mapped.bottom)/10000f));
                    }
                    result.add(new Match(index,position,length,snippet==null?"":snippet,boxes));
                    next=position+length;
                }
                if(result.size()<maxHits || next>=total)next=-1;
                return new SearchPage(result,next);
            }
        }
    }
    public static final class Outline {
        public final String title;public final int page,depth;
        public Outline(String title,int page,int depth) {this.title=title;this.page=page;this.depth=depth;}
    }
    public synchronized List<Outline> outline() {
        List<Outline> rows=new ArrayList<>();flatten(doc().getTableOfContents(),rows,0);return rows;
    }
    private void flatten(List<PdfDocument.Bookmark> entries,List<Outline> rows,int depth) {
        if(depth>32)return;
        for(PdfDocument.Bookmark entry:entries) {
            if(rows.size()>=5000)return;
            long page=entry.getPageIdx();
            if(page>=0 && page<doc().getPageCount()) rows.add(new Outline(entry.getTitle()==null?"":entry.getTitle(),(int)page,depth));
            flatten(entry.getChildren(),rows,depth+1);
        }
    }
    @Override public synchronized void close() {
        PdfDocument value=document;document=null;if(value!=null)value.close();
    }
}
