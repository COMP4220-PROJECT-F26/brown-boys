(() => {
 // Match the shared navigation on all screens; preserve existing step navigation and saved drafts.
 document.documentElement.dataset.studyPlanner='unified';
 // Group/grade/mock links use real pages; no unrelated page is hidden behind another tool's wizard.
 const link=document.querySelector('.app-sidebar [aria-current="page"]');
 if(link&&window.matchMedia?.('(max-width:900px)')?.matches)link.scrollIntoView?.({block:'nearest',inline:'center'});
 const query=new URL(location.href).searchParams;
 if(location.pathname==='/mistakes'&&query.get('from')==='mock'){
  const note=document.createElement('p');note.className='notice';note.textContent='Review the questions you missed in your mock exam. Add the instructions and your answers below. The timer stores totals only, so it cannot identify individual mistakes automatically.';
  document.querySelector('main')?.prepend(note);
 }
})();
